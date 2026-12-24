package com.aneto.registo_horas_service.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.UUID;

@Configuration
public class TrialExpiryGuard implements WebMvcConfigurer {
    private final JdbcClient db;

    public TrialExpiryGuard(JdbcClient db) {
        this.db = db;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        protect(registry, "GESTAO_HORAS", "/api/registos/**", "/api/ausencias/**");
        protect(registry, "AGENDA", "/api/v1/eventos/**");
        protect(registry, "PROACT_PESSOAL", "/api/v1/orcamento/**");
        protect(registry, "PLANOS_TREINOS", "/api/v1/training/**", "/api/v1/planos/**",
                "/api/planos/**", "/api/registros-treino/**");
    }

    private void protect(InterceptorRegistry registry, String plan, String... paths) {
        registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
            @Override
            public boolean preHandle(jakarta.servlet.http.HttpServletRequest request,
                                     HttpServletResponse response, Object handler) {
                if ("OPTIONS".equals(request.getMethod()) || request.isUserInRole("ADMIN")) return true;
                var principal = request.getUserPrincipal();
                if (principal == null) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    return false;
                }
                try {
                    if (entitled(UUID.fromString(principal.getName()), plan)) return true;
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                } catch (IllegalArgumentException invalidIdentity) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                } catch (DataAccessException unavailable) {
                    response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                }
                return false;
            }
        }).addPathPatterns(paths).excludePathPatterns("/api/registos/perfil", "/api/registos/companies", "/api/registos/companies/**");
    }

    boolean entitled(UUID actor, String plan) {
        if ("PLANOS_TREINOS".equals(plan) && db.sql("""
                SELECT EXISTS (SELECT 1 FROM registos.training_acquisition a
                    JOIN auth.tb_users u ON u.public_id=a.client_id
                    WHERE a.client_id=:actor AND a.source='PURCHASE'
                      AND u.enabled AND u.role IN ('USER','ESTAGIARIO'))
                """).param("actor",actor).query(Boolean.class).single()) return true;
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM registos.personal_access
                               WHERE account_id = :actor AND plan = :plan)
                """).param("actor", actor).param("plan", plan).query(Boolean.class).single();
    }
}
