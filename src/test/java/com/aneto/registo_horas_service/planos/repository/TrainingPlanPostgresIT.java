package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TrainingPlanPostgresIT {
    @Test
    void exactOwnershipLookupAndReviewedJsonAreCompatibleWithLegacyStorage() throws Exception {
        String url = System.getProperty("training.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/training_phase_one_test"),
                "Serve um PostgreSQL descartável local com o nome training_phase_one_test.");
        var mapper = new ObjectMapper().findAndRegisterModules();
        String key = "planos/aluno/plan/legacy.json";
        try (var sessions = new Configuration()
                .addAnnotatedClass(Plano.class).addAnnotatedClass(PlanoDados.class)
                .addAnnotatedClass(com.aneto.registo_horas_service.planos.modelos.LegacyPlanRead.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "training_test")
                .setProperty("hibernate.connection.password", "training_local_test")
                .setProperty("hibernate.hbm2ddl.create_namespaces", "true")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory()) {
            var legacy = mapper.readTree("""
                    {"userProfile":{"studentName":"Aluno"},"summary":"Plano legado","plan":[]}
                    """);
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var plans = repositories.getRepository(PlanoRepository.class);
                var contents = repositories.getRepository(PlanoDadosRepository.class);
                var plan = new Plano();
                plan.setNomeAluno("aluno");
                plan.setEstadoPlano(EstadoPlano.ATIVO);
                plan.setEstadoPedido(EstadoPedido.FINALIZADO);
                plan.setLink(key);
                plans.save(plan);
                contents.save(new PlanoDados(key, legacy, null, "Aluno"));
                var privatePlan = new Plano();
                privatePlan.setNomeAluno("owner-id");
                privatePlan.setClienteId(new java.util.UUID(0, 901));
                privatePlan.setContaAssociada(true);
                privatePlan.setEspecialista("reviewer-id");
                privatePlan.setEstadoPlano(EstadoPlano.ATIVO);
                privatePlan.setEstadoPedido(EstadoPedido.PENDENTE);
                privatePlan.setLink("fixture/private");
                plans.save(privatePlan);
            });
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var plans = repositories.getRepository(PlanoRepository.class);
                var page = org.springframework.data.domain.PageRequest.of(0, 10);
                assertEquals(0, plans.findVisiblePlans(false, false, "owner-id", null, null, page)
                        .getTotalElements());
                assertEquals(1, plans.findVisiblePlans(false, false, new java.util.UUID(0, 901).toString(), null, null, page)
                        .getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false, false, new java.util.UUID(0, 901).toString(), "outra", null, page)
                        .getTotalElements());
                assertEquals(1, plans.findVisiblePlans(false, true, "reviewer-id", null, null, page)
                        .getTotalElements());
                assertEquals(0, plans.findVisiblePlans(false, true, "other-id", null, null, page)
                        .getTotalElements());
                assertEquals(2, plans.findVisiblePlans(true, false, "admin-id", null, null, page)
                        .getTotalElements());
                assertTrue(plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "alu", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).isEmpty());
                assertEquals(key, plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "aluno", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).orElseThrow().getLink());
                var storage = new PlanoDbStorage(repositories.getRepository(PlanoDadosRepository.class), mapper);
                assertEquals(key, plans.findForUpdate(plans.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                        "aluno", EstadoPlano.ATIVO, EstadoPedido.FINALIZADO).orElseThrow().getId()).orElseThrow().getLink());
                var plan = storage.loadForExecution(key).orElseThrow();
                assertEquals("Plano legado", plan.getSummary());
                assertNull(plan.getClinicalReview());
                plan.setClinicalReview(new TrainingPlanResponse.ClinicalReview(
                        "revisor", Instant.parse("2026-03-01T10:00:00Z"), "1"));
                storage.save(key, plan);
            });
            sessions.inTransaction(session -> {
                var repositories = new JpaRepositoryFactory(session);
                var storage = new PlanoDbStorage(repositories.getRepository(PlanoDadosRepository.class), mapper);
                assertEquals("revisor", storage.load(key).orElseThrow().getClinicalReview().reviewer());
            });
        }
    }
}
