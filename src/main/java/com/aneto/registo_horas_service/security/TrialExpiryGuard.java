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
    // Only the diary controller may delegate these operations to its owner/invitation check.
    public interface PilotDiary {
        boolean freePilotEnabled();
    }

    public static final String WORKOUTS = "proact.trialExpiryGuard.workouts";
    private static final String DIARY = "/api/v1/training/diary";
    private static final java.util.Set<String> PILOT_PATHS = java.util.Set.of(
            DIARY, DIARY + "/access", DIARY + "/foods", DIARY + "/meals", DIARY + "/meals/{id}",
            DIARY + "/water", DIARY + "/water/{id}", DIARY + "/export", DIARY + "/pilot/quota",
            DIARY + "/pilot/consent", DIARY + "/plus/analyses");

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
                    UUID actor = UUID.fromString(principal.getName());
                    if ("DELETE".equals(request.getMethod())
                            && handler instanceof org.springframework.web.method.HandlerMethod action
                            && action.getBean() instanceof CoachHistoryController
                            && "withdraw".equals(action.getMethod().getName())) return true;
                    // Match the resolved Spring mapping, never a user-controlled URI prefix.
                    if ("PLANOS_TREINOS".equals(plan)
                            && handler instanceof org.springframework.web.method.HandlerMethod method
                            && method.getBean() instanceof PilotDiary diary && diary.freePilotEnabled()
                            && request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)
                                instanceof String pattern && PILOT_PATHS.contains(pattern)) {
                        if (DIARY.equals(pattern) && !"DELETE".equals(request.getMethod())) {
                            boolean allowed;
                            try {
                                allowed = entitled(actor, plan);
                            } catch (DataAccessException unavailable) {
                                allowed = false;
                            }
                            request.setAttribute(WORKOUTS, allowed);
                        }
                        return true;
                    }
                    // Includes diary/plans: Training here, then Nutrition and plan ownership in the controller.
                    if (entitled(actor, plan)) return true;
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
