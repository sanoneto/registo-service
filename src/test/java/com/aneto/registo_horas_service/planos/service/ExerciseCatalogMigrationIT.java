package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.Relation;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.sql.DriverManager;
import java.util.List;
import java.util.Set;

import static com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind.*;
import static org.junit.jupiter.api.Assertions.*;

class ExerciseCatalogMigrationIT {
    @Test
    void migrationsPreserveAllExerciseIdsNamesAndVideosAndSupportReviewHistory() throws Exception {
        String url = System.getProperty("catalog.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/exercise_catalog_test"));
        int expectedCount;
        String user = "training_test";
        String password = "training_local_test";
        try (var connection = DriverManager.getConnection(url, user, password);
             var sql = connection.createStatement()) {
            sql.execute("create temp table original_catalog as select id from registos.exercises");
            String baseline = snapshot(sql);
            Flyway.configure().dataSource(url, user, password).defaultSchema("registos")
                    .baselineOnMigrate(true).baselineVersion("4").load().migrate();
            assertEquals(baseline, snapshot(sql));
            try (var counts = sql.executeQuery("select count(*), count(*) filter(where scope='PROFESSIONAL') from registos.training_catalog_partition")) {
                assertTrue(counts.next());
                expectedCount = counts.getInt(1);
                assertEquals(379, counts.getInt(2));
            }
            try (var rows = sql.executeQuery("select state, count(*) from registos.exercise_catalog_metadata group by state")) {
                assertTrue(rows.next());
                assertEquals("PENDING_REVIEW", rows.getString(1));
                assertEquals(expectedCount, rows.getInt(2));
                assertFalse(rows.next());
            }
        }

        try (var sessions = new Configuration().addAnnotatedClass(Exercises.class)
                .addAnnotatedClass(ExerciseCatalogMetadata.class).addAnnotatedClass(ExerciseCatalogChange.class)
                .setProperty("hibernate.connection.url", url).setProperty("hibernate.connection.username", user)
                .setProperty("hibernate.connection.password", password).buildSessionFactory()) {
            long[] selected = new long[1];
            sessions.inTransaction(session -> {
                var repos = new JpaRepositoryFactory(session);
                var exercises = repos.getRepository(ExerciseRepository.class);
                var metadata = repos.getRepository(ExerciseCatalogMetadataRepository.class);
                var changes = repos.getRepository(ExerciseCatalogChangeRepository.class);
                var service = new ExerciseMetadataService(exercises, metadata, changes, new ObjectMapper());
                var rows = service.list(null, null, false);
                assertEquals(expectedCount, rows.size());
                var flags = rows.stream().flatMap(row -> row.flags().stream()).collect(
                        java.util.stream.Collectors.groupingBy(java.util.function.Function.identity(),
                                java.util.TreeMap::new, java.util.stream.Collectors.counting()));
                System.out.println("CATALOG_AUDIT " + flags);
                selected[0] = rows.getFirst().id();
                var links = Set.of(new Relation(rows.get(1).id(), REGRESSION),
                        new Relation(rows.get(2).id(), PROGRESSION), new Relation(rows.get(3).id(), EQUIVALENT));
                var proposed = service.propose(selected[0], 0L, ExerciseMetadataServiceTest.fixture(), links,
                        ExerciseMetadataService.ProposalSource.AI, "proposal fixture", "fixture-account");
                assertEquals(State.PROPOSED, proposed.state());
                assertTrue(metadata.findAllByStateOrderByExerciseId(State.VERIFIED).isEmpty());
                assertEquals(links, proposed.relations());
            });
            sessions.inTransaction(session -> {
                var repos = new JpaRepositoryFactory(session);
                var service = new ExerciseMetadataService(repos.getRepository(ExerciseRepository.class),
                        repos.getRepository(ExerciseCatalogMetadataRepository.class),
                        repos.getRepository(ExerciseCatalogChangeRepository.class), new ObjectMapper());
                var current = service.detail(selected[0]);
                assertEquals(3, current.relations().size());
                assertEquals(ExerciseMetadataServiceTest.fixture(), current.metadata());
                assertEquals(State.VERIFIED, service.review(selected[0], current.revision(), State.VERIFIED,
                        "human fixture", "fixture-reviewer").state());
                assertEquals(List.of("VERIFIED", "AI_PROPOSAL"), service.history(selected[0], PageRequest.of(0, 10))
                        .map(ExerciseCatalogChange::getAction).getContent());
                assertEquals(List.of(selected[0]), repos.getRepository(ExerciseCatalogMetadataRepository.class)
                        .findAllByStateOrderByExerciseId(State.VERIFIED).stream()
                        .map(ExerciseCatalogMetadata::getExerciseId).toList());
                var verified = service.detail(selected[0]);
                var replacement = service.propose(selected[0], verified.revision(), verified.metadata(), verified.relations(),
                        ExerciseMetadataService.ProposalSource.MANUAL, "new fixture", "fixture-account");
                assertEquals(State.REJECTED, service.review(selected[0], replacement.revision(), State.REJECTED,
                        "rejection fixture", "fixture-reviewer").state());
            });
        }
    }

    private String snapshot(java.sql.Statement sql) throws java.sql.SQLException {
        try (var rows = sql.executeQuery("""
                SELECT count(*), md5(string_agg(jsonb_build_array(id, name, video_url)::text, ',' ORDER BY id))
                FROM registos.exercises JOIN original_catalog USING(id)
                """)) {
            assertTrue(rows.next());
            assertEquals(453, rows.getInt(1));
            String digest = rows.getString(2);
            System.out.println("Inventário: 453 exercícios; checksum " + digest);
            return digest;
        }
    }
}
