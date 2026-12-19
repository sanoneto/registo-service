package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.*;
import com.aneto.registo_horas_service.planos.service.PhaseTransitionService.Action;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OptPhasePolicyTest {
    private final ProtocolRegistry registry = new ProtocolRegistry();
    private final ExerciseCatalogMetadataRepository catalogue = mock(ExerciseCatalogMetadataRepository.class);
    private final OptPhasePolicy policy = new OptPhasePolicy(registry, catalogue);

    @Test void firstAssessmentDoesNotPermitProgression() {
        for (var rule : registry.rules()) {
            var ready = new Readiness(Screening.CLEARED, rule.goals().iterator().next(), rule.preparation(),
                    Capacity.INDEPENDENT, List.of(), true);
            var transition = new PhaseTransitionService(registry, policy);
            assertEquals(Action.ENTER, transition.assess(null, rule.id(), ready).action());
            if (!rule.id().equals("nasm_estabilizacao"))
                assertEquals(Action.HOLD, transition.assess("nasm_estabilizacao", rule.id(), ready).action());
            assertFalse(policy.preparationIssues(rule, new Readiness(Screening.CLEARED, ready.goal(), Set.of(),
                    Capacity.INDEPENDENT, List.of(), true)).isEmpty());
            assertFalse(policy.preparationIssues(rule, new Readiness(Screening.CLEARED, ready.goal(), rule.preparation(),
                    Capacity.INDEPENDENT, List.of(new Observation(true, false, false)), true)).isEmpty());
        }
    }

    @Test
    void allFivePhasesUseVersionedDosesAndKnownProtocolIds() {
        when(catalogue.findAllById(any())).thenReturn(List.of(
                exercise(101, Pattern.SQUAT, Level.LOW, ExerciseCatalogMetadata.State.VERIFIED),
                exercise(102, Pattern.LUNGE, Level.HIGH, ExerciseCatalogMetadata.State.VERIFIED),
                exercise(103, Pattern.SQUAT, Level.MODERATE, ExerciseCatalogMetadata.State.VERIFIED)));
        assertEquals(5, registry.rules().size());
        for (var rule : registry.rules()) {
            var doses = new ArrayList<ExerciseDose>();
            for (var dose : rule.sequence()) {
                long id = switch (dose.role()) {
                    case STABILITY -> 102L;
                    case POWER -> 103L;
                    default -> 101L;
                };
                doses.add(new ExerciseDose(id, 4L, dose.role(), dose.sets().min(), dose.reps().min(), dose.tempo(),
                        dose.percent1rm() == null ? null : dose.percent1rm().min(), dose.role() == Role.POWER));
            }
            var plan = plan(rule, doses, 0, rule.restAfterBlockSeconds().min(), Set.of(Equipment.DUMBBELL));
            var result = policy.assess(plan);
            assertTrue(result.valid(), result.issues().toString());
            assertEquals(ProtocolRegistry.VERSION, result.version());
            assertEquals(rule.phase(), result.phase());
            assertEquals(rule, registry.require(rule.phase().name()));
        }
        assertThrows(IllegalArgumentException.class, () -> registry.require("unknown"));
        assertThrows(IllegalArgumentException.class, () -> registry.require(""));
    }

    @Test
    void refusesUnverifiedOrStaleCatalogueRevisionsAndMissingEquipment() {
        var rule = registry.forPhase(OptPhase.STABILIZATION_ENDURANCE);
        var dose = new ExerciseDose(101, 4, Role.CONTROL, 2, 15, Tempo.CONTROLLED_421, 60, false);
        when(catalogue.findAllById(any())).thenReturn(List.of(
                exercise(101, Pattern.SQUAT, Level.LOW, ExerciseCatalogMetadata.State.PROPOSED)));
        assertIssue(policy.assess(plan(rule, List.of(dose), 0, 60, Set.of(Equipment.DUMBBELL))), "CATALOG_REVISION_NOT_VERIFIED");
        when(catalogue.findAllById(any())).thenReturn(List.of(
                exercise(101, Pattern.SQUAT, Level.LOW, ExerciseCatalogMetadata.State.VERIFIED)));
        assertIssue(policy.assess(plan(rule, List.of(dose), 0, 60, Set.of())), "EQUIPMENT_UNAVAILABLE");
        var staleDose = new ExerciseDose(101, 3, Role.CONTROL, 2, 15, Tempo.CONTROLLED_421, 60, false);
        assertIssue(policy.assess(plan(rule, List.of(staleDose), 0, 60, Set.of(Equipment.DUMBBELL))), "CATALOG_REVISION_NOT_VERIFIED");
    }

    @Test
    void rejectsWrongPairOrderRecoveryIntensityAndSameStability() {
        var rule = registry.forPhase(OptPhase.STRENGTH_ENDURANCE);
        when(catalogue.findAllById(any())).thenReturn(List.of(
                exercise(101, Pattern.SQUAT, Level.LOW, ExerciseCatalogMetadata.State.VERIFIED),
                exercise(102, Pattern.LUNGE, Level.LOW, ExerciseCatalogMetadata.State.VERIFIED)));
        var strength = new ExerciseDose(101, 4, Role.STRENGTH, 2, 8, Tempo.CONTROLLED_202, 80, false);
        var stability = new ExerciseDose(102, 4, Role.STABILITY, 3, 10, Tempo.CONTROLLED_421, 55, false);
        var wrongStability = policy.assess(plan(rule, List.of(strength, stability), 5, 120, Set.of(Equipment.DUMBBELL)));
        assertIssue(wrongStability, "REST_OUTSIDE_BOUNDS");
        assertIssue(wrongStability, "PAIR_SETS_MUST_MATCH");
        assertIssue(wrongStability, "PAIR_REQUIRES_GREATER_STABILIZATION_AT_LOWER_INTENSITY");
        var wrongOrder = policy.assess(plan(rule, List.of(stability, strength), 0, 40, Set.of(Equipment.DUMBBELL)));
        assertIssue(wrongOrder, "DOSE_OR_ROLE_OUTSIDE_BOUNDS");
        assertIssue(policy.assess(plan(rule, List.of(strength), 0, 40, Set.of(Equipment.DUMBBELL))),
                "INVALID_EXERCISE_SEQUENCE_LENGTH");
    }

    @Test
    void rejectsPowerWithoutObservedHighVelocityAndBiomechanicalMatch() {
        var rule = registry.forPhase(OptPhase.POWER);
        when(catalogue.findAllById(any())).thenReturn(List.of(
                exercise(101, Pattern.SQUAT, Level.LOW, ExerciseCatalogMetadata.State.VERIFIED),
                exercise(102, Pattern.HORIZONTAL_PUSH, Level.HIGH, ExerciseCatalogMetadata.State.VERIFIED)));
        var strength = new ExerciseDose(101, 4, Role.STRENGTH, 3, 5, Tempo.CONTROLLED_FAST, 100, false);
        var power = new ExerciseDose(102, 4, Role.POWER, 3, 9, Tempo.EXPLOSIVE_INTENT, null, false);
        var result = policy.assess(plan(rule, List.of(strength, power), 0, 180, Set.of(Equipment.DUMBBELL)));
        assertIssue(result, "DOSE_OR_ROLE_OUTSIDE_BOUNDS");
        assertIssue(result, "PAIR_BIOMECHANICALLY_INCOMPATIBLE");
    }

    @Test
    void transitionUsesPreparationCapacityGoalAndObservedHistory() {
        var service = new PhaseTransitionService(registry, policy);
        var prepared = readiness(Goal.STRENGTH);
        assertEquals(Action.PROGRESS, service.assess("nasm_resistencia_forca", "nasm_forca_maxima", prepared).action());
        assertEquals(Action.MAINTAIN, service.assess("nasm_forca_maxima", "nasm_forca_maxima", prepared).action());
        assertEquals(Action.REGRESS, service.assess("nasm_forca_maxima", "nasm_resistencia_forca", prepared).action());
        var basic = new Readiness(Screening.CLEARED, Goal.GENERAL_FITNESS, Set.of(Preparation.FOUNDATIONAL_CONTROL),
                Capacity.NEEDS_ADAPTATION, List.of());
        assertEquals(Action.ENTER, service.assess(null, "nasm_estabilizacao", basic).action());
        var unprepared = new Readiness(Screening.CLEARED, Goal.POWER, Set.of(), Capacity.NEEDS_SUPERVISION, List.of());
        var hold = service.assess("nasm_resistencia_forca", "nasm_potencia", unprepared);
        assertEquals(Action.HOLD, hold.action());
        assertTrue(hold.reasons().containsAll(List.of("TECHNICAL_PREPARATION_INSUFFICIENT",
                "FUNCTIONAL_CAPACITY_REQUIRES_ADAPTATION", "INSUFFICIENT_OBSERVED_HISTORY")));
        var symptomatic = new Readiness(Screening.REVIEW_REQUIRED, Goal.STRENGTH,
                EnumSet.allOf(Preparation.class), Capacity.INDEPENDENT, prepared.recentSessions());
        assertEquals(Action.PROFESSIONAL_REVIEW, service.assess("nasm_forca_maxima", "nasm_resistencia_forca", symptomatic).action());
        var notRecovered = new Readiness(Screening.CLEARED, Goal.STRENGTH,
                EnumSet.allOf(Preparation.class), Capacity.INDEPENDENT, List.of(new Observation(true, true, true),
                new Observation(true, true, false)));
        assertTrue(service.assess("nasm_resistencia_forca", "nasm_forca_maxima", notRecovered).reasons()
                .contains("RECENT_TOLERANCE_OR_RECOVERY_INSUFFICIENT"));
        assertTrue(service.assess("nasm_forca_maxima", "nasm_potencia", prepared).reasons().contains("GOAL_MISMATCH"));
    }

    @Test
    void syntheticProfilesWithTheSameObservationsHaveTheSameDecision() {
        record Profile(int age, String declaredExperience, Readiness observations) {}
        var younger = new Profile(24, "beginner", readiness(Goal.STRENGTH));
        var older = new Profile(68, "advanced", readiness(Goal.STRENGTH));
        var service = new PhaseTransitionService(registry, policy);
        assertEquals(service.assess(null, "nasm_forca_maxima", younger.observations()),
                service.assess(null, "nasm_forca_maxima", older.observations()));
    }

    private static void assertIssue(Result result, String code) {
        assertFalse(result.valid());
        assertTrue(result.issues().stream().anyMatch(issue -> issue.endsWith(":" + code)), result.issues().toString());
    }

    private static Assessment plan(Rule rule, List<ExerciseDose> doses, int between, int after, Set<Equipment> equipment) {
        var day = new Session(List.of(new Block(doses, between, after)));
        return new Assessment(rule.id(), readiness(rule.goals().iterator().next()), equipment, Set.of(), List.of(day, day));
    }

    private static Readiness readiness(Goal goal) {
        return new Readiness(Screening.CLEARED, goal, EnumSet.allOf(Preparation.class), Capacity.INDEPENDENT,
                List.of(new Observation(true, true, true), new Observation(true, true, true)));
    }

    private static ExerciseCatalogMetadata exercise(long id, Pattern pattern, Level stability, ExerciseCatalogMetadata.State state) {
        var result = new ExerciseCatalogMetadata(id);
        result.setRevision(4);
        result.setState(state);
        result.setMetadata(new ExerciseMetadata(Set.of(Muscle.GLUTEALS), Set.of(), Set.of(pattern), Set.of(Plane.SAGITTAL),
                Set.of(Equipment.DUMBBELL), Set.of(), Level.MODERATE, stability, Level.MODERATE, Level.LOW, Laterality.BILATERAL,
                Set.of(Contraction.CONCENTRIC, Contraction.ECCENTRIC), Articulation.MULTI_JOINT,
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(ProtocolRegistry.NASM_MODEL)));
        return result;
    }
}
