package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation;
import com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class LegacyTrainingDelegationPostgresIT {
    @Test
    void grantsAndRevokesPerOperationAndSerializesDuplicateWrites() throws Exception {
        String url = System.getProperty("catalog.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/exercise_catalog_test"));
        Flyway.configure().dataSource(url, "training_test", "training_local_test").defaultSchema("registos")
                .baselineOnMigrate(true).baselineVersion("4").load().migrate();
        var configuration = new Configuration().addAnnotatedClass(LegacyTrainingDelegation.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "training_test")
                .setProperty("hibernate.connection.password", "training_local_test");
        UUID professional = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        String member = "synthetic-" + owner;
        String fingerprint = UUID.randomUUID().toString().replace("-", "").repeat(2);
        UUID purchaseKey = UUID.randomUUID();
        try (var db = configuration.buildSessionFactory()) {
            db.inTransaction(session -> {
                session.createNativeMutationQuery("CREATE SCHEMA IF NOT EXISTS auth").executeUpdate();
                session.createNativeMutationQuery("""
                        CREATE TABLE IF NOT EXISTS auth.tb_users (
                          id bigserial PRIMARY KEY, public_id uuid, numero_socio varchar(255), enabled boolean
                        )
                        """).executeUpdate();
                session.createNativeMutationQuery("""
                        INSERT INTO auth.tb_users(public_id, numero_socio, enabled) VALUES (:id, :member, true)
                        """).setParameter("id", owner).setParameter("member", member).executeUpdate();
                session.createNativeMutationQuery("""
                        INSERT INTO registos.legacy_training_delegation(professional_id, practitioner_id, operation)
                        VALUES (:professional, :owner, 'CREATE_RECORD')
                        """).setParameter("professional", professional).setParameter("owner", owner).executeUpdate();
                var repository = new JpaRepositoryFactory(session).getRepository(LegacyTrainingDelegationRepository.class);
                assertEquals(1, repository.lockPermission(professional, "CREATE_RECORD", member).size());
                assertTrue(repository.lockPermission(professional, "CREATE_PAYMENT", member).isEmpty());
                assertTrue(repository.lockPermission(professional, "CREATE_RECORD", "other").isEmpty());
            });
            try (var pool = Executors.newFixedThreadPool(2)) {
                var ready = new CyclicBarrier(2);
                Callable<Integer> attempt = () -> {
                    ready.await(10, TimeUnit.SECONDS);
                    return db.fromTransaction(session -> {
                        var repository = new JpaRepositoryFactory(session).getRepository(LegacyTrainingDelegationRepository.class);
                        repository.prepareGuard(member);
                        assertEquals(member, repository.lockMember(member));
                        return repository.reservePurchase(purchaseKey, fingerprint);
                    });
                };
                var a = pool.submit(attempt);
                var b = pool.submit(attempt);
                assertEquals(1, a.get(10, TimeUnit.SECONDS) + b.get(10, TimeUnit.SECONDS));
            }
            db.inTransaction(session -> {
                session.createNativeMutationQuery("""
                        UPDATE registos.legacy_training_delegation SET revoked_at=now() WHERE professional_id=:id
                        """).setParameter("id", professional).executeUpdate();
                var repository = new JpaRepositoryFactory(session).getRepository(LegacyTrainingDelegationRepository.class);
                assertTrue(repository.lockPermission(professional, "CREATE_RECORD", member).isEmpty());
            });
        }
    }
}
