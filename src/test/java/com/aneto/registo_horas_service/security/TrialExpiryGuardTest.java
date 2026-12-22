package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class TrialExpiryGuardTest {
    @Test
    void expiredRequestsAreForbiddenButProfileAndOtherModulesStayAvailable() throws Exception {
        var guard = new TrialExpiryGuard(null) {
            @Override boolean entitled(UUID actor, String plan) {
                return "AGENDA".equals(plan);
            }
        };
        class Routes extends org.springframework.web.servlet.config.annotation.InterceptorRegistry {
            java.util.List<Object> mapped() { return getInterceptors(); }
        }
        var routes = new Routes();
        guard.addInterceptors(routes);
        for (String path : java.util.List.of("/api/registos", "/api/ausencias/1", "/api/v1/orcamento",
                "/api/planos/1", "/api/v1/planos", "/api/v1/training/assessments/1",
                "/api/registros-treino", "/api/registos/perfil", "/api/v1/eventos")) {
            var request = new org.springframework.mock.web.MockHttpServletRequest("GET", path);
            UUID id = UUID.randomUUID();
            request.setUserPrincipal(id::toString);
            org.springframework.web.util.ServletRequestPathUtils.parseAndCache(request);
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            for (var route : routes.mapped()) {
                var interceptor = (org.springframework.web.servlet.handler.MappedInterceptor) route;
                if (interceptor.matches(request)) interceptor.preHandle(request, response, this);
            }
            boolean allowed = path.endsWith("/perfil") || path.endsWith("/eventos");
            assertEquals(allowed ? 200 : 403, response.getStatus(), path);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "dashboard.pg.port", matches = "[0-9]{2,5}")
    void expiryDoesNotOverrideGrantsOrSubscriptions() {
        var ds = new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:" + System.getProperty("dashboard.pg.port") + "/dashboard_test",
                "postgres", System.getenv("DASHBOARD_PG_PASSWORD"));
        var db = JdbcClient.create(ds);
        var guard = new TrialExpiryGuard(db);
        new TransactionTemplate(new DataSourceTransactionManager(ds)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID id = UUID.randomUUID();
            db.sql("INSERT INTO auth.tb_users(public_id) VALUES (?)").param(id).update();
            db.sql("""
                    INSERT INTO billing.dashboard_trials(scope_key,account_id,plan,granted_by,started_at,expires_at)
                    VALUES (:key,:id,'AGENDA',:id,now()-interval '15 days',now())
                    """).param("key","module:"+id+":AGENDA").param("id",id).update();
            assertFalse(guard.entitled(id,"AGENDA"));
            assertFalse(guard.entitled(id,"GESTAO_HORAS"));
            assertFalse(guard.entitled(UUID.randomUUID(),"AGENDA"));
            db.sql("INSERT INTO billing.tb_subscriptions(user_public_id,module_code,status) VALUES (?,'AGENDA','ACTIVE')")
                    .param(id).update();
            assertTrue(guard.entitled(id,"AGENDA"));
            db.sql("UPDATE billing.tb_subscriptions SET status='CANCELED' WHERE user_public_id=?").param(id).update();
            assertFalse(guard.entitled(id,"AGENDA"));
            db.sql("INSERT INTO auth.user_allowed_modules(user_id,module_name) SELECT id,'Agenda' FROM auth.tb_users WHERE public_id=?")
                    .param(id).update();
            assertTrue(guard.entitled(id,"AGENDA"));
        });
    }
}
