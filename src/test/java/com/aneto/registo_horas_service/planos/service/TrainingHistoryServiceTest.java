package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.modelos.TrainingSessionObservation;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingSessionObservationRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingHistoryServiceTest {
    private static final UUID PLAN = new UUID(0, 40);
    private static final String OWNER = new UUID(0, 41).toString();
    private static final String SPECIALIST = "synthetic-specialist";
    private final PlanoService plans = mock(PlanoService.class);
    private final PlanoDbStorage storage = mock(PlanoDbStorage.class);
    private final ExerciseCatalogMetadataRepository exercise = mock(ExerciseCatalogMetadataRepository.class);
    private final TrainingSessionObservationRepository entries = mock(TrainingSessionObservationRepository.class);
    private final TrainingHistoryService history = new TrainingHistoryService(
            new TrainingExecutionAuthorization(plans, storage, new ClinicalEligibilityService()), exercise, entries,
            new ObjectMapper().findAndRegisterModules());
    private final PlanoResponseDTO plan = PlanoResponseDTO.builder().nomeAluno(OWNER).contaAssociada(true).clienteId(UUID.fromString(OWNER)).disponivel(true)
            .estadoPlano("ATIVO").estadoPedido("FINALIZADO").especialista(SPECIALIST).link("synthetic-content").build();
    private final TrainingExercise work = TrainingExercise.builder().exerciseId(999L).name("fixture exercise")
            .sets("1").reps("8-12").cargaSugerida("50 kg").build();
    private final TrainingPlanResponse content = TrainingPlanResponse.builder()
            .validationStatus("VALIDACAO_TECNICA").userProfile(UserProfileRequest.builder().protocol("nasm_hipertrofia").age(35).pathology("nenhuma")
                    .clinicalScreening(new ClinicalScreening(true, false, false, ClinicalScreening.FunctionalCapacity.INDEPENDENT)).build())
            .plan(List.of(new TrainingDay("Synthetic day", List.of(work)))).build();

    @BeforeEach
    void configure() {
        when(plans.getByPlanoById(PLAN)).thenReturn(plan);
        when(plans.lockPlanForUpdate(PLAN)).thenReturn(plan);
        when(storage.loadForExecution("synthetic-content")).thenReturn(Optional.of(content));
        when(storage.load("synthetic-content")).thenReturn(Optional.of(content));
        var metadata = new ExerciseCatalogMetadata(999L);
        metadata.setRevision(13);
        metadata.setState(ExerciseCatalogMetadata.State.VERIFIED);
        metadata.setMetadata(ExerciseMetadataServiceTest.fixture());
        when(exercise.findAllById(List.of(999L))).thenReturn(List.of(metadata));
        when(entries.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void separatesPrescribedDoseObservedDoseCatalogueRevisionAndProvenance() {
        var specialist = actor(SPECIALIST, "ESPECIALISTA");
        var submission = submission(history.planVersion(PLAN, specialist), 13, true);
        var first = history.record(PLAN, UUID.randomUUID(), submission, specialist);
        var series = first.details().sets().getFirst();
        assertEquals(Source.PROFESSIONAL_OBSERVED, first.details().observationSource());
        assertEquals(Source.SYSTEM_CALCULATED, first.details().calculationSource());
        assertEquals(Completion.COMPLETE, first.details().completion());
        assertEquals(8, series.prescribedRepsMin());
        assertEquals(12, series.prescribedRepsMax());
        assertEquals(new BigDecimal("50"), series.prescribedKg());
        assertEquals(new BigDecimal("47.5"), series.observation().actualKg());
        assertEquals(13L, series.observation().exerciseRevision());
        assertEquals(java.time.DayOfWeek.MONDAY, first.trainingWeek().getDayOfWeek());
    }

    @Test
    void requiresApprovalForClinicalExecutionAndPlanHistory() {
        var owner = actor(OWNER, "USER");
        var specialist = actor(SPECIALIST, "ESPECIALISTA");
        content.setValidationStatus("REVISTO_POR_PROFISSIONAL");
        content.setClinicalReview(new TrainingPlanResponse.ClinicalReview(SPECIALIST, Instant.EPOCH,
                ClinicalEligibilityService.POLICY_VERSION));
        var request = submission(history.planVersion(PLAN, owner), 13, false);
        plan.setEstadoPedido("PENDENTE");
        plan.setDisponivel(false);
        assertThrows(AccessDeniedException.class, () -> history.record(PLAN, UUID.randomUUID(), request, owner));
        assertThrows(AccessDeniedException.class, () -> history.record(PLAN, UUID.randomUUID(), request, specialist));
        assertThrows(AccessDeniedException.class, () -> history.history(PLAN, owner));
        plan.setEstadoPedido("FINALIZADO");
        plan.setDisponivel(true);
        assertEquals(Completion.INCOMPLETE, history.record(PLAN, UUID.randomUUID(), request, owner).details().completion());
        assertThrows(AccessDeniedException.class, () -> history.history(PLAN, actor("outsider", "USER")));
        assertThrows(AccessDeniedException.class, () -> history.recent(PLAN, actor("different-specialist", "ESPECIALISTA"), Instant.now()));
    }

    @Test
    void replaysExactRetriesAndRejectsChangedDuplicatesVersionsOrExercises() {
        var owner = actor(OWNER, "USER");
        var key = UUID.randomUUID();
        var request = submission(history.planVersion(PLAN, owner), 13, true);
        var saved = new TrainingSessionObservation[1];
        when(entries.saveAndFlush(any())).thenAnswer(call -> saved[0] = call.getArgument(0));
        var first = history.record(PLAN, key, request, owner);
        when(entries.findBySubjectAndPlanIdAndSessionKey(OWNER, PLAN, key)).thenReturn(Optional.of(saved[0]));
        assertEquals(first, history.record(PLAN, key, request, owner));
        assertThrows(ResponseStatusException.class, () -> history.record(PLAN, key, submission(request.planVersion(), 13, false), owner));
        assertThrows(ResponseStatusException.class, () -> history.record(PLAN, UUID.randomUUID(), submission("0".repeat(64), 13, true), owner));
        assertThrows(ResponseStatusException.class, () -> history.record(PLAN, UUID.randomUUID(), submission(request.planVersion(), 12, true), owner));
        when(entries.existsBySubjectAndPlanIdAndDayAndPerformedAt(eq(OWNER), eq(PLAN), eq("Synthetic day"), any())).thenReturn(true);
        assertThrows(ResponseStatusException.class, () -> history.record(PLAN, UUID.randomUUID(), request, owner));
        verify(entries, times(1)).saveAndFlush(any());
    }

    @Test
    void historyRequiresThePinnedRevisionEvenAfterAnApprovedExtension() {
        var authorization = new TrainingExecutionAuthorization(plans, storage, new ClinicalEligibilityService());
        var compatibility = mock(CatalogueRevisionCompatibility.class);
        when(compatibility.accepts(any(), eq(1L))).thenReturn(true);
        var guard = new PrescriptionCatalogueGuard(exercise, compatibility);
        org.springframework.test.util.ReflectionTestUtils.setField(authorization, "prescriptionCatalogue", guard);
        var recorder = new TrainingHistoryService(authorization, exercise, entries, new ObjectMapper().findAndRegisterModules());
        var pinned = new DevRevisionTest().plan(999L, 10);
        content.setDeterministicPrescription(new com.aneto.registo_horas_service.planos.dto.Prescription.Result(
                "VALIDATED_PREVIEW", pinned, Map.of(), Map.of(), Map.of(), List.of(), List.of()));
        var owner = actor(OWNER, "USER");
        var version = recorder.planVersion(PLAN,owner);
        assertThrows(ResponseStatusException.class, () ->
                recorder.record(PLAN, UUID.randomUUID(), submission(version,13,true), owner));
        var accepted = recorder.record(PLAN, UUID.randomUUID(), submission(version,1,true), owner);
        assertEquals(1L, accepted.details().sets().getFirst().observation().exerciseRevision());
        when(compatibility.accepts(any(), eq(1L))).thenReturn(false);
        assertThrows(AccessDeniedException.class, () ->
                recorder.record(PLAN, UUID.randomUUID(), submission(version,1,true), owner));
        verify(entries,times(1)).saveAndFlush(any());
    }

    private Submission submission(String version, long revision, boolean completed) {
        return new Submission(version, "Synthetic day", Instant.parse("2026-09-10T12:00:00Z"),
                List.of(new SetInput(999L, revision, 1, new BigDecimal("47.5"), 10, 40, 7, null,
                        Technique.CONTROLLED, Symptom.NONE, true, completed, Instant.parse("2026-09-10T12:01:00Z"))), null);
    }

    private UsernamePasswordAuthenticationToken actor(String subject, String role) {
        var token = new UsernamePasswordAuthenticationToken(subject, null, AuthorityUtils.createAuthorityList("ROLE_" + role));
        token.setDetails(new VerifiedUsername(subject));
        return token;
    }
}
