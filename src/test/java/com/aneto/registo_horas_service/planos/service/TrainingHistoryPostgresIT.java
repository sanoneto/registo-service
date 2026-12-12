package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.modelos.TrainingSessionObservation;
import com.aneto.registo_horas_service.planos.repository.TrainingSessionObservationRepository;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.sql.DriverManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class TrainingHistoryPostgresIT {
    @Test
    void storesStructuredHistoryAndEnforcesUniquenessUnderConcurrentWrites() throws Exception {
        String url = System.getProperty("catalog.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/exercise_catalog_test"));
        String user = "training_test";
        String password = "training_local_test";
        Flyway.configure().dataSource(url, user, password).defaultSchema("registos")
                .baselineOnMigrate(true).baselineVersion("4").load().migrate();

        UUID plan = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        String subject = UUID.randomUUID().toString();
        Instant time = Instant.parse("2026-09-10T12:00:00Z");
        var session = new Session(key, plan, "a".repeat(64), "Synthetic", time,
                LocalDate.parse("2026-09-07"), time, subject, new Details("nasm_hipertrofia", Source.PROFESSIONAL_OBSERVED,
                Source.SYSTEM_CALCULATED, Completion.UNKNOWN, null, null, List.of()));
        try (var sessions = new Configuration().addAnnotatedClass(TrainingSessionObservation.class)
                .setProperty("hibernate.connection.url", url).setProperty("hibernate.connection.username", user)
                .setProperty("hibernate.connection.password", password).buildSessionFactory()) {
            sessions.inTransaction(transaction -> {
                var history = new JpaRepositoryFactory(transaction).getRepository(TrainingSessionObservationRepository.class);
                history.saveAndFlush(new TrainingSessionObservation(subject, "b".repeat(64), session));
            });
            sessions.inTransaction(transaction -> {
                var history = new JpaRepositoryFactory(transaction).getRepository(TrainingSessionObservationRepository.class);
                assertEquals(session, history.findBySubjectAndPlanIdAndSessionKey(subject, plan, key).orElseThrow().snapshot());
                assertTrue(history.findTop100BySubjectAndPlanIdOrderByPerformedAtDescIdDesc(UUID.randomUUID().toString(), plan).isEmpty());
                assertEquals(1, history.findTop100BySubjectAndPerformedAtGreaterThanEqualOrderByPerformedAtDescIdDesc(subject, time).size());
            });
        }

        try (var executors = Executors.newFixedThreadPool(2)) {
            var barrier = new CyclicBarrier(2);
            Callable<Integer> race = () -> {
                try (var connection = DriverManager.getConnection(url, user, password);
                     var sql = connection.prepareStatement("""
                             INSERT INTO registos.training_session_observation
                             (subject,session_key,plan_id,plan_version,day,performed_at,training_week,recorded_at,recorded_by,request_digest,details)
                             VALUES (?, ?, ?, ?, 'Concurrent fixture', '2026-09-11T12:00:00Z', '2026-09-07',
                                     '2026-09-11T12:00:00Z', ?, ?, '{}'::jsonb)
                             ON CONFLICT DO NOTHING
                             """)) {
                    sql.setString(1, subject);
                    sql.setObject(2, UUID.randomUUID());
                    sql.setObject(3, plan);
                    sql.setString(4, "a".repeat(64));
                    sql.setString(5, subject);
                    sql.setString(6, "b".repeat(64));
                    barrier.await(10, TimeUnit.SECONDS);
                    return sql.executeUpdate();
                }
            };
            var first = executors.submit(race);
            var second = executors.submit(race);
            assertEquals(1, first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS));
        }
    }
}
