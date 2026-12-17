package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class OptPhasePolicy {
    public enum Screening { CLEARED, INCOMPLETE, REVIEW_REQUIRED }

    public record Readiness(@NotNull Screening screening, @NotNull Goal goal,
                            @NotNull Set<@NotNull Preparation> observedPreparation,
                            @NotNull Capacity capacity,
                            @NotNull @Size(max = 12) List<@NotNull @Valid Observation> recentSessions,
                            @com.fasterxml.jackson.annotation.JsonIgnore boolean assessedEntry) {
        public Readiness(Screening screening, Goal goal, Set<Preparation> preparation,
                         Capacity capacity, List<Observation> sessions) {
            this(screening, goal, preparation, capacity, sessions, false);
        }
    }
    public record Observation(boolean techniqueMaintained, boolean effortTolerated, boolean recovered) {
        boolean supportsProgression() { return techniqueMaintained && effortTolerated && recovered; }
    }

    public record ExerciseDose(@PositiveOrZero long exerciseId, @PositiveOrZero long catalogRevision,
                               @NotNull Role role, @Min(1) int sets, @Min(1) int reps,
                               @NotNull Tempo tempo, @Min(1) @Max(100) Integer percent1rm,
                               boolean lowLoadHighVelocityObserved) {}
    public record Block(@NotEmpty @Size(max = 2) List<@NotNull @Valid ExerciseDose> exercises,
                        @Min(0) int restBetweenExercisesSeconds, @Min(0) int restAfterBlockSeconds) {}
    public record Session(@NotEmpty @Size(max = 30) List<@NotNull @Valid Block> blocks) {}
    public record Assessment(@NotBlank String protocolId, @NotNull @Valid Readiness readiness,
                             @NotNull Set<@NotNull Equipment> equipment,
                             @NotNull @Size(max = 30) Set<@NotBlank String> declaredConditions,
                             @NotEmpty @Size(max = 7) List<@NotNull @Valid Session> sessions, Level experience) {
        public Assessment(String protocolId, Readiness readiness, Set<Equipment> equipment,
                          Set<String> declaredConditions, List<Session> sessions) {
            this(protocolId, readiness, equipment, declaredConditions, sessions, null);
        }
    }
    public record Result(String version, OptPhase phase, boolean valid, List<String> issues) {}

    private final ProtocolRegistry registry;
    private final ExerciseCatalogMetadataRepository catalogue;

    public List<String> preparationIssues(Rule rule, Readiness readiness) {
        var issues = new ArrayList<String>();
        if (readiness.screening() != Screening.CLEARED) return List.of("SCREENING_REQUIRES_REVIEW");
        if (!rule.goals().contains(readiness.goal())) issues.add("GOAL_MISMATCH");
        if (!readiness.observedPreparation().containsAll(rule.preparation())) issues.add("TECHNICAL_PREPARATION_INSUFFICIENT");
        if (readiness.capacity() == Capacity.NEEDS_SUPERVISION
                || (rule.phase() != OptPhase.STABILIZATION_ENDURANCE && readiness.capacity() != Capacity.INDEPENDENT)) {
            issues.add("FUNCTIONAL_CAPACITY_REQUIRES_ADAPTATION");
        }
        var history = readiness.recentSessions();
        if (rule.phase() != OptPhase.STABILIZATION_ENDURANCE && history.size() < 2
                && !(readiness.assessedEntry() && history.isEmpty())) {
            issues.add("INSUFFICIENT_OBSERVED_HISTORY");
        }
        if (history.stream().skip(Math.max(0, history.size() - 2L)).anyMatch(item -> !item.supportsProgression())) {
            issues.add("RECENT_TOLERANCE_OR_RECOVERY_INSUFFICIENT");
        }
        return List.copyOf(issues);
    }

    @Transactional(readOnly = true)
    public Result assess(Assessment assessment) {
        return assess(assessment,null);
    }

    Result assess(Assessment assessment, Map<Long,ExerciseEligibilityFilter.Candidate> eligible) {
        var rule = registry.require(assessment.protocolId());
        var issues = new ArrayList<>(preparationIssues(rule, assessment.readiness()));
        if (!issues.isEmpty()) return result(rule, issues);
        if (!rule.weeklyFrequency().contains(assessment.sessions().size())) issues.add("WEEKLY_FREQUENCY_OUTSIDE_BOUNDS");

        var ids = new HashSet<Long>();
        assessment.sessions().forEach(session -> session.blocks().forEach(block ->
                block.exercises().forEach(exercise -> ids.add(exercise.exerciseId()))));
        var verified = new HashMap<Long, ExerciseEligibilityFilter.Candidate>();
        if(eligible!=null) verified.putAll(eligible); else
        catalogue.findAllById(ids).forEach(item -> {
            if (item.getState() == ExerciseCatalogMetadata.State.VERIFIED && item.getMetadata() != null) {
                verified.put(item.getExerciseId(), new ExerciseEligibilityFilter.Candidate(item.getExerciseId(),item.getRevision(),"",item.getMetadata()));
            }
        });
        for (int day = 0; day < assessment.sessions().size(); day++) {
            var blocks = assessment.sessions().get(day).blocks();
            for (int block = 0; block < blocks.size(); block++) {
                String location = "SESSION_" + (day + 1) + "_BLOCK_" + (block + 1) + ":";
                validateBlock(rule, blocks.get(block), assessment, verified, location, issues);
            }
        }
        return result(rule, issues);
    }

    private void validateBlock(Rule rule, Block block, Assessment assessment, Map<Long, ExerciseEligibilityFilter.Candidate> verified,
                               String location, List<String> issues) {
        var exercises = block.exercises();
        if (exercises.size() != rule.sequence().size()) {
            issues.add(location + "INVALID_EXERCISE_SEQUENCE_LENGTH");
            return;
        }
        if (block.restBetweenExercisesSeconds() != 0 || !rule.restAfterBlockSeconds().contains(block.restAfterBlockSeconds())) {
            issues.add(location + "REST_OUTSIDE_BOUNDS");
        }
        var metadata = new ArrayList<ExerciseMetadata>();
        for (int index = 0; index < exercises.size(); index++) {
            var prescription = exercises.get(index);
            var expected = rule.sequence().get(index);
            if (!matchesDose(expected, prescription)) issues.add(location + "DOSE_OR_ROLE_OUTSIDE_BOUNDS");
            var item = verified.get(prescription.exerciseId());
            if (item == null || item.revision() != prescription.catalogRevision()) {
                issues.add(location + "CATALOG_REVISION_NOT_VERIFIED");
                continue;
            }
            var data = item.metadata();
            if (!ExerciseEligibilityFilter.roleAllowed(prescription.exerciseId(), rule.phase(), prescription.role()))
                issues.add(location + "STRENGTH_ONLY_VARIANT");
            if ((!data.eligibilityExtensions().isEmpty() || prescription.exerciseId() == 49 && rule.phase() == OptPhase.POWER)
                    && !ExerciseEligibilityFilter.allowed(prescription.exerciseId(), data, rule.phase(), assessment.experience()))
                issues.add(location + "PHASE_LEVEL_NOT_APPROVED");
            var eligibility = ExerciseMetadataService.evaluate(data, assessment.equipment(), assessment.declaredConditions());
            if (!eligibility.equipmentAvailable()) issues.add(location + "EQUIPMENT_UNAVAILABLE");
            if (!eligibility.matchedRestrictions().isEmpty()) issues.add(location + "CONDITIONAL_RESTRICTION");
            if (expected.role() == Role.STRENGTH && (rule.phase() == OptPhase.MAXIMAL_STRENGTH || rule.phase() == OptPhase.POWER)
                    && data.articulation() != Articulation.MULTI_JOINT) {
                issues.add(location + "HEAVY_LIFT_REQUIRES_MULTI_JOINT_MOVEMENT");
            }
            metadata.add(data);
        }
        if (rule.paired() && exercises.getFirst().sets() != exercises.getLast().sets()) {
            issues.add(location + "PAIR_SETS_MUST_MATCH");
        }
        if (rule.paired() && metadata.size() == 2) {
            var first = metadata.getFirst();
            var second = metadata.getLast();
            var firstDose = exercises.getFirst();
            var secondDose = exercises.getLast();
            if (firstDose.exerciseId() == secondDose.exerciseId() || !compatiblePatterns(rule, first.patterns(), second.patterns())
                    || Collections.disjoint(first.primaryMuscles(), second.primaryMuscles())) {
                issues.add(location + "PAIR_BIOMECHANICALLY_INCOMPATIBLE");
            }
            if (rule.phase() == OptPhase.STRENGTH_ENDURANCE
                    && (second.stabilityDemand().ordinal() <= first.stabilityDemand().ordinal()
                    || firstDose.percent1rm() == null || secondDose.percent1rm() == null
                    || secondDose.percent1rm() >= firstDose.percent1rm())) {
                issues.add(location + "PAIR_REQUIRES_GREATER_STABILIZATION_AT_LOWER_INTENSITY");
            }
        }
    }

    static boolean compatiblePatterns(Rule rule, Set<Pattern> first, Set<Pattern> second) {
        if (!Collections.disjoint(first, second)) return true;
        return rule.phase() == OptPhase.STRENGTH_ENDURANCE
                && first.contains(Pattern.SQUAT) && second.contains(Pattern.LUNGE);
    }

    private boolean matchesDose(Dose expected, ExerciseDose prescription) {
        if (expected.role() != prescription.role() || expected.tempo() != prescription.tempo()
                || !expected.sets().contains(prescription.sets()) || !expected.reps().contains(prescription.reps())) {
            return false;
        }
        if (expected.intensity() == Intensity.LOW_LOAD_HIGH_VELOCITY) {
            return prescription.percent1rm() == null && prescription.lowLoadHighVelocityObserved();
        }
        return prescription.percent1rm() != null && expected.percent1rm().contains(prescription.percent1rm())
                && (prescription.percent1rm() != 100 || prescription.reps() == 1)
                && !prescription.lowLoadHighVelocityObserved();
    }

    private Result result(Rule rule, List<String> issues) {
        return new Result(rule.version(), rule.phase(), issues.isEmpty(), issues.stream().distinct().toList());
    }
}
