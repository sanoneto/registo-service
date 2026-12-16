package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Readiness;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Screening;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Preparation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.Authentication;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingProgressionServiceTest {
    @Test
    void replacesSubmittedHistoryWithCurrentAuthorisedEvidenceAcrossRepeatedPreviews() {
        var history = mock(TrainingHistoryService.class);
        var catalogue = mock(ExerciseCatalogMetadataRepository.class);
        var prescriptions = mock(PrescriptionOrchestrator.class);
        var eligibility = mock(ExerciseEligibilityFilter.class);
        var registry = new ProtocolRegistry();
        var phases = new PhaseTransitionService(registry, new OptPhasePolicy(registry, catalogue));
        var service = new TrainingProgressionService(history, new RecoveryPolicy(), new ProgressionPolicy("fixture", 2, 2),
                phases, registry, prescriptions, eligibility, catalogue);

        var plan = new UUID(0, 76);
        var actor = mock(Authentication.class);
        when(history.recent(eq(plan), eq(actor), any())).thenReturn(List.of(observation(plan, 2, 9), observation(plan, 5, 9)));
        var relevant = new ExerciseCatalogMetadata(10001L);
        relevant.setRevision(9);
        when(catalogue.findAllById(any())).thenReturn(List.of(relevant));
        when(prescriptions.generate(any())).thenReturn(new Result("INSUFFICIENT_ELIGIBILITY", null, Map.of(), Map.of(),
                Map.of(), List.of(), List.of("FIXTURE_NO_PERSISTENCE")));
        var request = new Context("nasm_resistencia_forca",
                new Readiness(Screening.CLEARED, Goal.ENDURANCE, EnumSet.allOf(Preparation.class), Capacity.INDEPENDENT, List.of()),
                Level.MODERATE, Recovery.NORMAL, Set.of(Equipment.DUMBBELL), Set.of(),
                List.of(new Availability(DayOfWeek.MONDAY, 30), new Availability(DayOfWeek.WEDNESDAY, 30)),
                Set.of(), Set.of(), Map.of(4000L, true), Set.of());

        var first = service.preview(plan, request, actor);
        var second = service.preview(plan, request, actor);
        assertEquals(first, second);
        assertEquals(PhaseTransitionService.Action.PROGRESS, first.transition().action());
        var captured = ArgumentCaptor.forClass(Context.class);
        verify(prescriptions, times(2)).generate(captured.capture());
        assertEquals(2, captured.getValue().readiness().recentSessions().size());
        assertEquals(Set.of(10001L), captured.getValue().highEffortIds());
        assertEquals(Map.of(10001L, true), captured.getValue().latestTolerated());
        assertEquals(Set.of(Equipment.DUMBBELL), captured.getValue().equipment());
        verify(prescriptions, never()).validateManual(any(), any());

        relevant.setRevision(10);
        service.preview(plan, request, actor);
        verify(prescriptions, times(3)).generate(captured.capture());
        assertEquals(Set.of(), captured.getValue().highEffortIds());
        assertEquals(Map.of(), captured.getValue().latestTolerated());
    }

    private TrainingHistory.Session observation(UUID plan, int days, long revision) {
        var now = Instant.now().minus(java.time.Duration.ofDays(days));
        var item = new SetInput(10001L, revision, 1, null, 10, 30, 7, 3, Technique.CONTROLLED,
                Symptom.NONE, true, true, null);
        return new TrainingHistory.Session(new UUID(0, days), plan, "synthetic", "A", now, LocalDate.now(), now, "fixture",
                new Details("nasm_estabilizacao", Source.PROFESSIONAL_OBSERVED, Source.SYSTEM_CALCULATED,
                        Completion.COMPLETE, Source.PRACTITIONER_DECLARED, new CheckIn(2, 4, 1, false),
                        List.of(new SetRecord(item, 10, 12, null, 1, Set.of(Muscle.PECTORALS)),
                                new SetRecord(new SetInput(10001L, revision, 2, null, 10, 30, 8, 2, Technique.CONTROLLED,
                                        Symptom.NONE, true, true, null), 10, 12, null, 1, Set.of(Muscle.PECTORALS)))));
    }
}
