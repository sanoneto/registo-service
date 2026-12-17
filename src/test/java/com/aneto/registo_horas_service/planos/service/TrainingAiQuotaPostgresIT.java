package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.TrainingAiDailyQuota;
import com.aneto.registo_horas_service.planos.repository.TrainingAiQuotaRepository;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TrainingAiQuotaPostgresIT {
    @Test
    void survivesRestartAndSerializesConcurrentSharedReservations() throws Exception {
        String url = System.getProperty("catalog.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/exercise_catalog_test"));
        Flyway.configure().dataSource(url, "training_test", "training_local_test").defaultSchema("registos")
                .baselineOnMigrate(true).baselineVersion("4").load().migrate();
        var day = LocalDate.of(2042, 1, 1);
        String first = UUID.randomUUID().toString();
        String other = UUID.randomUUID().toString();

        try (var sessions = database(url).buildSessionFactory()) {
            reserve(sessions, day, first);
        }
        try (var restarted = database(url).buildSessionFactory()) {
            assertThrows(TrainingAiQuotaService.LimitReached.class, () -> reserve(restarted, day, first));
            try (var workers = Executors.newFixedThreadPool(2)) {
                var ready = new CyclicBarrier(2);
                Callable<Boolean> attempt = () -> {
                    ready.await(10, TimeUnit.SECONDS);
                    try {
                        reserve(restarted, day, other);
                        return true;
                    } catch (TrainingAiQuotaService.LimitReached denied) {
                        return false;
                    }
                };
                var a = workers.submit(attempt);
                var b = workers.submit(attempt);
                assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            }
            assertThrows(TrainingAiQuotaService.LimitReached.class,
                    () -> reserve(restarted, day, UUID.randomUUID().toString()));
            reserve(restarted, day.plusDays(1), first);
        }
    }

    private static Configuration database(String url) {
        return new Configuration().addAnnotatedClass(TrainingAiDailyQuota.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "training_test")
                .setProperty("hibernate.connection.password", "training_local_test");
    }

    private static void reserve(org.hibernate.SessionFactory factory, LocalDate day, String subject) {
        factory.inTransaction(session -> {
            var repository = new JpaRepositoryFactory(session).getRepository(TrainingAiQuotaRepository.class);
            new TrainingAiQuotaService(repository, mock(TrainingExecutionAuthorization.class), mock(PlanoService.class), 1, 300)
                    .reserve(day, subject, 100, 2, 200);
        });
    }
}
