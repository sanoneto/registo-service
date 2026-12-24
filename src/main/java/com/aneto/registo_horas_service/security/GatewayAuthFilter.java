package com.aneto.registo_horas_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.stream.Collectors;

@Component
public class GatewayAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(GatewayAuthFilter.class);
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLES_HEADER = "X-User-Roles";

    private final TrainingBearerIdentity trainingIdentity;

    public GatewayAuthFilter(TrainingBearerIdentity trainingIdentity) {
        this.trainingIdentity = trainingIdentity;
    }

    private boolean requiresVerifiedIdentity(HttpServletRequest request) {
        String path = org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        return isUnder(path, "/api/v1/eventos") || isUnder(path, "/api/ausencias")
                || isUnder(path, "/api/registos") || isUnder(path, "/api/auditoria")
                || isUnder(path, "/api/v1/admin/monitoring") || isUnder(path, "/api/admin/expenses")
                || isUnder(path, "/api/v1/orcamento") || isUnder(path, "/api/v1/training") || isUnder(path, "/api/v1/planos")
                || isUnder(path, "/api/planos") || isUnder(path, "/api/admin/exercises")
                || isUnder(path, "/api/registros-treino") || isUnder(path, "/api/planosPagamento")
                || (isUnder(path, "/api/precos-pt") && !"GET".equals(request.getMethod()));
    }

    private boolean isUnder(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/") || path.startsWith(prefix + ";");
    }

    /**
     * Ignora rotas do Actuator e Documentação para não barrar o Health Check do Coolify.
     */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // Revalidar o bearer e a sessão também no retorno de DeferredResult.
        return false;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return isUnder(path, "/api/v1/contabilista") || isUnder(path, "/internal/faturas/email") ||
                path.startsWith("/actuator") ||
                path.startsWith("/swagger-ui") ||
                path.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        boolean companyRoute = isUnder(org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(request), "/api/v1/empresas");
        if (companyRoute || requiresVerifiedIdentity(request)) {
            final org.springframework.security.core.Authentication authentication;
            try {
                String bearer = request.getHeader("Authorization");
                authentication = companyRoute ? trainingIdentity.authenticateCompanyMember(bearer) : trainingIdentity.authenticate(bearer);
            } catch (org.springframework.dao.DataAccessException unavailable) {
                io.micrometer.core.instrument.Metrics.counter("training.session.validation", "outcome", "unavailable").increment();
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return;
            }
            if (authentication == null) {
                io.micrometer.core.instrument.Metrics.counter("training.session.validation", "outcome", "denied").increment();
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            io.micrometer.core.instrument.Metrics.counter("training.session.validation", "outcome", "accepted").increment();
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(request, response);
            return;
        }

        String userId = request.getHeader(USER_ID_HEADER);
        String rolesString = request.getHeader(USER_ROLES_HEADER);

        try {
            if (userId != null && !userId.isBlank() && rolesString != null && !rolesString.isBlank()) {

                Collection<SimpleGrantedAuthority> authorities = Arrays.stream(rolesString.split(","))
                        .map(String::trim)
                        .filter(role -> !role.isEmpty())
                        .map(role -> {
                            String trimmedRole = role.toUpperCase();
                            return trimmedRole.startsWith("ROLE_")
                                    ? new SimpleGrantedAuthority(trimmedRole)
                                    : new SimpleGrantedAuthority("ROLE_" + trimmedRole);
                        })
                        .collect(Collectors.toList());

                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        userId,
                        null,
                        authorities
                );

                SecurityContextHolder.getContext().setAuthentication(authentication);
                log.debug("Autenticação configurada para o user: {}", userId);
            } else {
                // Log apenas para rotas que deveriam ter autenticação via Gateway
                log.warn("Acesso sem headers de Gateway em rota protegida: {}", request.getRequestURI());
            }

            filterChain.doFilter(request, response);

        } catch (Exception e) {
            log.error("Erro crítico no GatewayAuthFilter para URI {}: {}", request.getRequestURI(), e.getMessage());
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write("Erro na autenticação interna.");
        }
    }
}
