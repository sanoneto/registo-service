package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.flywaydb.core.Flyway;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExerciseClassificationPilotIT {
    private record Sample(List<ExerciseClassificationDraft> proposals) {}

    @Test
    void stagesOnlyTheTwentyRealInventoryIdsAndKeepsCatalogDecisionsIntact() throws Exception {
        String url = System.getProperty("catalog.pg.url", "");
        assertTrue(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/exercise_catalog_test"));
        String user = "training_test";
        String password = "training_local_test";
        Flyway.configure().dataSource(url, user, password).defaultSchema("registos")
                .baselineOnMigrate(true).baselineVersion("4").load().migrate();
        String baseline = snapshot(url, user, password);
        var mapper = new ObjectMapper();
        var sample = mapper.readerFor(Sample.class)
                .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .<Sample>readValue(Path.of(System.getProperty("catalog.sample.path", "docs/catalog-classification/pilot-v1.json")).toFile());
        var refined = mapper.readerFor(Sample.class)
                .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .<Sample>readValue(Path.of(System.getProperty("catalog.refined.path", "docs/catalog-classification/pilot-v2.json")).toFile());
        assertEquals(20, sample.proposals().size());
        assertEquals(sample.proposals().stream().map(ExerciseClassificationDraft::exerciseId).toList(),
                refined.proposals().stream().map(ExerciseClassificationDraft::exerciseId).toList());

        try (var factory = Validation.buildDefaultValidatorFactory();
             var sessions = new Configuration().addAnnotatedClass(Exercises.class)
                     .addAnnotatedClass(ExerciseCatalogMetadata.class).addAnnotatedClass(ExerciseCatalogChange.class)
                     .addAnnotatedClass(ExerciseClassificationProposal.class).addAnnotatedClass(ExerciseClassificationBudget.class)
                     .addAnnotatedClass(ExerciseVideoReview.class).setProperty("hibernate.connection.url", url).setProperty("hibernate.connection.username", user)
                     .setProperty("hibernate.connection.password", password).buildSessionFactory()) {
            sessions.inTransaction(session -> {
                var repos = new JpaRepositoryFactory(session);
                var exercise = repos.getRepository(ExerciseRepository.class);
                var metadata = repos.getRepository(ExerciseCatalogMetadataRepository.class);
                var changes = repos.getRepository(ExerciseCatalogChangeRepository.class);
                var classification = repos.getRepository(ExerciseClassificationProposalRepository.class);
                ObjectProvider<ChatModel> ai = mock(ObjectProvider.class);
                var video = new ExerciseVideoReviewService(exercise, repos.getRepository(ExerciseVideoReviewRepository.class));
                var service = new ExerciseClassificationService(exercise, metadata, classification,
                        repos.getRepository(ExerciseClassificationBudgetRepository.class),
                        new ExerciseMetadataService(exercise, metadata, changes, mapper), ai, mapper, factory.getValidator(), video);
                var staged = service.importPilot(sample.proposals(), "pilot-review-fixture");
                assertEquals(20, staged.size());
                assertEquals(1, staged.stream().map(ExerciseClassificationProposal::getBatchId).distinct().count());
                assertTrue(staged.stream().allMatch(item -> item.getOrigin() == ExerciseClassificationProposal.Origin.ASSISTED_SAMPLE
                        && item.getVersion().equals(ExerciseClassificationService.VERSION)
                        && !item.getProposal().path("uncertainFields").isEmpty()));
                var progress = service.progress();
                assertEquals(453, progress.catalogSize());
                assertEquals(20, progress.proposedExercises());
                assertEquals(20, progress.uncertain());
                assertEquals(20, progress.reviewQueue().size());
                assertEquals(20, progress.distinctLimit());
                assertTrue(staged.stream().allMatch(item -> item.getProposal().path("optConditions").size() == 6));
                var counts = staged.stream().flatMap(item ->
                                item.getProposal().path("qualityFindings").findValuesAsText("severity").stream())
                        .collect(java.util.stream.Collectors.groupingBy(java.util.function.Function.identity(),
                                java.util.TreeMap::new, java.util.stream.Collectors.counting()));
                System.out.println("CATALOG_PILOT_QUALITY " + counts);
                var chosen = sample.proposals().getFirst();
                var excluded = exercise.findAll().stream()
                        .map(Exercises::getId).filter(id -> sample.proposals().stream().noneMatch(p -> id.equals(p.exerciseId())))
                        .findFirst().orElseThrow();
                var overBudget = new ExerciseClassificationDraft(excluded, chosen.biomechanics(), chosen.rationale(),
                        chosen.uncertainFields(), chosen.sourceIds(), chosen.metadata(), Set.of());
                assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                        () -> service.importPilot(List.of(overBudget), "fixture")).getStatusCode());
                assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                        () -> service.generate(Set.of(chosen.exerciseId()), "fixture")).getStatusCode());
                verifyNoInteractions(ai);
                var originals = staged.stream().collect(java.util.stream.Collectors.toMap(
                        ExerciseClassificationProposal::getExerciseId, row -> row));
                var refinedRows = service.importPilot(refined.proposals(), ExerciseClassificationService.REFINED_VERSION,
                        "pilot-review-fixture");
                assertEquals(40, classification.count());
                assertEquals(20, service.progress().proposedExercises());
                assertEquals(20, refinedRows.size());
                var matrix = mapper.createArrayNode();
                for (var row : refinedRows) {
                    var previous = originals.get(row.getExerciseId());
                    assertEquals(previous.getId().longValue(), row.getProposal().path("supersedesProposalId").asLong());
                    var dimensions = row.getProposal().path("dimensions");
                    assertTrue(dimensions.path("intrinsic").has("patterns"));
                    assertTrue(dimensions.path("practitionerContext").has("functionalCapacity"));
                    assertTrue(dimensions.path("protocolContext").path("nonExclusive").asBoolean());
                    assertEquals(6, dimensions.path("protocolContext").path("requiredContext").size());
                    var entry = matrix.addObject().put("id", row.getExerciseId())
                            .put("name", row.getBaseline().path("name").asText());
                    entry.set("before", previous.getProposal().path("qualityFindings"));
                    entry.set("after", row.getProposal().path("qualityFindings"));
                }
                System.out.println("CATALOG_REFINEMENT_MATRIX " + java.util.Base64.getEncoder()
                        .encodeToString(matrix.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                assertEquals(41, video.queue().size());
                assertEquals(ExerciseVideoReview.State.PENDING, video.status(31L).state());
                assertEquals(ExerciseVideoReview.State.POTENTIALLY_INCOMPATIBLE, video.status(120L).state());
                assertTrue(video.status(326L).blocked());
                var blocked = video.status(69L);
                assertEquals(ExerciseVideoReview.State.UNAVAILABLE, blocked.state());
                assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> video.record(69L,
                        blocked.referenceHash(), blocked.revision(), ExerciseVideoReview.State.PENDING,
                        "fixture", "fixture")).getStatusCode());
                var validated = video.record(69L, blocked.referenceHash(), blocked.revision(),
                        ExerciseVideoReview.State.CONTENT_VERIFIED, "isolated fixture only", "professional-fixture");
                assertFalse(validated.blocked());
                assertEquals(2, video.history(69L).size());
                assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> video.record(69L,
                        blocked.referenceHash(), blocked.revision(), ExerciseVideoReview.State.UNAVAILABLE,
                        "fixture", "fixture")).getStatusCode());
            });
        }
        assertEquals(baseline, snapshot(url, user, password));
        System.out.println("CATALOG_PILOT 20 de 453 com propostas isoladas; 433 sem proposta; nenhum estado oficial alterado.");
    }

    private String snapshot(String url, String user, String password) throws java.sql.SQLException {
        try (var connection = DriverManager.getConnection(url, user, password);
             var sql = connection.createStatement();
             var rows = sql.executeQuery("""
                     SELECT count(*), md5(string_agg(jsonb_build_array(e.id,e.name,e.video_url,m.state,m.revision)::text, ',' ORDER BY e.id))
                     FROM registos.exercises e JOIN registos.exercise_catalog_metadata m ON m.exercise_id=e.id
                     """)) {
            assertTrue(rows.next());
            assertEquals(453, rows.getInt(1));
            return rows.getString(2);
        }
    }
}
