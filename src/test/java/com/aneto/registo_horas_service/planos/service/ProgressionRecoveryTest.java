package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import com.aneto.registo_horas_service.planos.service.ProgressionPolicy.Action;
import org.junit.jupiter.api.Test;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ProgressionRecoveryTest {
    private static final Instant TODAY = Instant.parse("2026-09-10T12:00:00Z");
    private static final CheckIn GOOD = new CheckIn(2, 4, 1, false);
    private final ProtocolRegistry registry = new ProtocolRegistry();
    private final RecoveryPolicy recovery = new RecoveryPolicy();
    private final ProgressionPolicy progression = new ProgressionPolicy("fixture", 2, 2);

    @Test
    void commercialSyntheticHistoryEligibility() {
        var catalogue=org.mockito.Mockito.mock(ExerciseCatalogMetadataRepository.class);
        var progressionService=new TrainingProgressionService(null,recovery,progression,null,registry,null,null,catalogue);
        var phases=new OptPhasePolicy(registry,catalogue);
        var profile=UserProfileRequest.builder().age(36).heightCm(175d).weightKg(70d)
                .objective("HYPERTROPHY").protocol("nasm_hipertrofia").pathology("Nenhuma")
                .frequencyPerWeek(2).durationPerSession("75 min").exerciseHistory("advanced_2_5y")
                .clinicalScreening(new ClinicalScreening(true,false,false,ClinicalScreening.FunctionalCapacity.INDEPENDENT)).build();
        new ProfileValidationService().validate(profile,true);
        new ClinicalEligibilityService().requireAutomaticEligibility(profile,true);
        var rule=registry.require(profile.getProtocol());
        var readiness=new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED,Goal.HYPERTROPHY,
                Set.of(ProtocolRegistry.Preparation.FOUNDATIONAL_CONTROL,ProtocolRegistry.Preparation.REPEATED_TOLERANCE),
                Capacity.INDEPENDENT,List.of());
        var context=new Context(profile.getProtocol(),readiness,Level.HIGH,Recovery.NORMAL,
                Set.of(Equipment.MAT,Equipment.DUMBBELL),Set.of(),List.of(new Availability(DayOfWeek.MONDAY,75),
                new Availability(DayOfWeek.THURSDAY,75)),Set.of(),Set.of(),Map.of(),Set.of());
        var latest=session(2,8,"50",Completion.COMPLETE,GOOD,Symptom.NONE,Source.PROFESSIONAL_OBSERVED,7L);
        var prior=session(5,8,"50",Completion.COMPLETE,GOOD,Symptom.NONE,Source.PROFESSIONAL_OBSERVED,7L);
        var declared=session(5,8,"50",Completion.COMPLETE,GOOD,Symptom.NONE,Source.PRACTITIONER_DECLARED,7L);
        var stale=session(29,8,"50",Completion.COMPLETE,GOOD,Symptom.NONE,Source.PROFESSIONAL_OBSERVED,7L);
        for(var history:List.of(List.<Session>of(),List.of(latest),List.of(latest,declared),List.of(latest,stale))){
            var screened=progressionService.screeningContext(context,TODAY,history);
            assertTrue(phases.preparationIssues(rule,screened.readiness()).contains("INSUFFICIENT_OBSERVED_HISTORY"));
        }
        var eligible=progressionService.screeningContext(context,TODAY,List.of(latest,prior));
        assertTrue(TrainingQuality.v1Profile(eligible));
        assertEquals(List.of(),phases.preparationIssues(rule,eligible.readiness()));
        var symptom=session(2,8,"50",Completion.COMPLETE,GOOD,Symptom.REQUIRES_REVIEW,Source.PROFESSIONAL_OBSERVED,7L);
        assertFalse(phases.preparationIssues(rule,progressionService.screeningContext(context,TODAY,List.of(symptom,prior)).readiness()).isEmpty());
    }

    @Test
    void missingEvidenceDoesNotInventRecoveryOrProgression() {
        var unknown = recovery.assess(TODAY, List.of());
        assertEquals(RecoveryPolicy.State.UNKNOWN, unknown.state());
        assertNull(unknown.averageRpe());
        assertNull(unknown.priorCompletedSets());
        assertEquals(Action.HOLD, decide(8, List.of()).action());
    }

    @Test
    void doubleProgressionKeepsVariablesSeparateAndRequiresProfessionalEvidence() {
        var baseline = List.of(session(2, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L),
                session(5, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L));
        var reps = decide(8, baseline);
        assertEquals(Action.INCREASE_REPS, reps.action());
        assertEquals(9, reps.nextReps());
        assertNull(reps.provisionalKg());
        assertNull(reps.nextSets());

        var top = List.of(session(2, 12, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L),
                session(5, 12, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L));
        var load = decide(12, top);
        assertEquals(Action.LOAD_REVIEW, load.action());
        assertEquals(new BigDecimal("51.00"), load.provisionalKg());
        assertNull(load.nextReps());

        var self = List.of(top.getFirst(), session(5, 12, "50", Completion.COMPLETE, GOOD,
                Symptom.NONE, Source.PRACTITIONER_DECLARED, 7L));
        assertEquals(Action.HOLD, decide(12, self).action());
        var replaced = List.of(top.getFirst(), session(5, 12, "50", Completion.COMPLETE, GOOD,
                Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 6L));
        assertEquals(Action.HOLD, decide(12, replaced).action());
    }

    @Test
    void stagnationSuggestsVolumeForReviewAndChangingLoadInvalidatesComparability() {
        var stable = List.of(session(2, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L),
                session(4, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L),
                session(6, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L));
        var volume = decide(8, stable);
        assertEquals(Action.VOLUME_REVIEW, volume.action());
        assertEquals(4, volume.nextSets());
        var changed = List.of(stable.getFirst(), session(5, 8, "55", Completion.COMPLETE, GOOD,
                Symptom.NONE, Source.PROFESSIONAL_OBSERVED, 7L));
        assertEquals("WORKLOAD_CHANGED", decide(8, changed).reason());
    }

    @Test
    void deloadAndSuspensionDependOnResponseRatherThanElapsedWeeks() {
        var tired = new CheckIn(4, 2, 4, false);
        var incomplete = List.of(
                session(2, 5, "50", Completion.INCOMPLETE, tired, Symptom.USUAL_MUSCLE_SORENESS, Source.PRACTITIONER_DECLARED, 7L),
                session(4, 6, "50", Completion.INCOMPLETE, tired, Symptom.NONE, Source.PRACTITIONER_DECLARED, 7L));
        assertEquals(RecoveryPolicy.State.DELOAD, recovery.assess(TODAY, incomplete).state());
        assertEquals(Action.DELOAD, decide(8, incomplete).action());
        var concern = List.of(session(2, 5, "50", Completion.INCOMPLETE, GOOD,
                Symptom.REQUIRES_REVIEW, Source.PRACTITIONER_DECLARED, 7L));
        assertEquals(RecoveryPolicy.State.SUSPEND, recovery.assess(TODAY, concern).state());
        assertEquals(Action.SUSPEND, decide(8, concern).action());
        var usual = List.of(session(3, 8, "50", Completion.COMPLETE, GOOD,
                Symptom.USUAL_MUSCLE_SORENESS, Source.PRACTITIONER_DECLARED, 7L));
        assertEquals(RecoveryPolicy.State.READY, recovery.assess(TODAY, usual).state());
    }

    @Test
    void syntheticEightWeekExampleDoesNotRequireWeeklyChanges() {
        var screened = Source.PROFESSIONAL_OBSERVED;
        var incomplete = new CheckIn(4, 2, 4, false);
        var weeks = List.of(
                decide(8, List.of()),
                decide(8, List.of(session(2, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L),
                        session(5, 8, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L))),
                decide(9, List.of(session(2, 9, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L),
                        session(5, 9, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L))),
                decide(10, List.of(session(2, 6, "50", Completion.INCOMPLETE, incomplete, Symptom.USUAL_MUSCLE_SORENESS, screened, 7L),
                        session(4, 7, "50", Completion.INCOMPLETE, incomplete, Symptom.NONE, screened, 7L))),
                decide(10, List.of(session(2, 10, "50", Completion.COMPLETE, GOOD, Symptom.NONE, Source.PRACTITIONER_DECLARED, 7L))),
                decide(12, List.of(session(2, 12, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L),
                        session(5, 12, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L))),
                decide(12, List.of(session(2, 12, "51", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L),
                        session(5, 12, "50", Completion.COMPLETE, GOOD, Symptom.NONE, screened, 7L))),
                decide(12, List.of(session(3, 10, "51", Completion.INCOMPLETE, GOOD, Symptom.REQUIRES_REVIEW, screened, 7L))));
        assertEquals(List.of(Action.HOLD, Action.INCREASE_REPS, Action.INCREASE_REPS, Action.DELOAD, Action.HOLD,
                Action.LOAD_REVIEW, Action.HOLD, Action.SUSPEND), weeks.stream().map(ProgressionPolicy.Decision::action).toList());
        assertEquals(9, weeks.get(1).nextReps());
        assertEquals(10, weeks.get(2).nextReps());
    }

    private ProgressionPolicy.Decision decide(int repetitions, List<Session> sessions) {
        var rule = registry.require("nasm_hipertrofia");
        var dose = rule.sequence().getFirst();
        return progression.assess(rule, dose, new ExerciseDose(10001, 7, dose.role(), 3, repetitions,
                dose.tempo(), 75, false), sessions, recovery.assess(TODAY, sessions));
    }

    private Session session(int daysAgo, int reps, String kilograms, Completion completion, CheckIn checkIn,
                            Symptom symptom, Source source, long revision) {
        var sets = new ArrayList<SetRecord>();
        for (int i = 1; i <= 3; i++) {
            var input = new SetInput(10001L, revision, i, new BigDecimal(kilograms), reps, 45, 7, 3,
                    Technique.CONTROLLED, symptom, true, completion == Completion.COMPLETE, null);
            sets.add(new SetRecord(input, 6, 12, new BigDecimal(kilograms), 3, Set.of(Muscle.PECTORALS)));
        }
        var date = TODAY.minus(java.time.Duration.ofDays(daysAgo));
        var key = new UUID(0, daysAgo);
        return new Session(key, new UUID(0, 1000), "fixture-version", "fixture", date,
                date.atOffset(ZoneOffset.UTC).toLocalDate(), date, "synthetic",
                new Details("nasm_hipertrofia", source, Source.SYSTEM_CALCULATED, completion, Source.PRACTITIONER_DECLARED, checkIn, sets));
    }
}
