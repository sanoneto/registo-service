package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Laterality;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Pattern;
import com.aneto.registo_horas_service.planos.dto.Prescription.Context;
import com.aneto.registo_horas_service.planos.dto.Prescription.Factor;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class ExerciseRanker {
    record Ranked(Candidate candidate, int score, List<Factor> factors) {}

    private final PrescriptionPolicy policy;

    Ranked rank(Candidate exercise, Context context, Set<Pattern> covered, Map<Muscle, Integer> muscleSets) {
        var data = exercise.metadata();
        boolean fitsGoal = data.goals().contains(context.readiness().goal());
        long newPatterns = data.patterns().stream().filter(pattern -> !covered.contains(pattern)).count();
        boolean coversRequested = data.patterns().stream().anyMatch(pattern -> context.requiredPatterns().contains(pattern)
                && !covered.contains(pattern));
        double muscleBalance = data.primaryMuscles().stream().mapToDouble(muscle -> 1.0 / (1 + muscleSets.getOrDefault(muscle, 0)))
                .average().orElse(0);
        // For repeat patterns, avoid hiding a heavily loaded prime mover behind the group average.
        if (context.readiness().goal() == Goal.HYPERTROPHY && newPatterns == 0) {
            muscleBalance = data.primaryMuscles().stream()
                    .mapToDouble(m -> 1.0 / (1 + muscleSets.getOrDefault(m, 0) / 4.0)).min().orElse(0);
        }
        Boolean history = context.latestTolerated().get(exercise.id());
        boolean bilateral = data.laterality() == Laterality.BILATERAL;
        boolean preferred = context.preferredIds().contains(exercise.id());
        boolean inferred=TechnicalCatalogue.inferred(exercise.revision());
        var factors = List.of(
                factor(0, "OBJECTIVE", fitsGoal ? 1 : 0, inferred ? "TECHNICAL_GOAL_MATCH" : fitsGoal ? "VERIFIED_GOAL_MATCH" : "NO_VERIFIED_GOAL_MATCH"),
                factor(1, "OPT_PHASE", 1, inferred ? "TECHNICAL_PHASE_REQUIRES_PLAN_REVIEW" : "VERIFIED_PHASE_AND_REQUIRED_CONTEXT"),
                factor(2, "BIOMECHANICAL_BALANCE", coversRequested ? 1 : (newPatterns > 0 ? 0.5 : 0) + muscleBalance * 0.5,
                        coversRequested ? "ADDS_REQUIRED_PATTERN" : newPatterns > 0 ? "ADDS_PATTERN" : "PATTERN_ALREADY_PRESENT"),
                factor(3, "TECHNIQUE_AND_CAPACITY", 1 - data.motorControlDemand().ordinal() * 0.25,
                        inferred ? "INFERRED_DEMAND_SCREENED_CONTEXT" : "VERIFIED_MOTOR_CONTROL_AND_CAPACITY"),
                factor(4, "HISTORY", Boolean.TRUE.equals(history) ? 1 : 0,
                        history == null ? "HISTORY_UNAVAILABLE" : history ? "OBSERVED_TOLERANCE" : "NO_RECENT_TOLERANCE"),
                factor(5, "TIME_EFFICIENCY", bilateral ? 1 : 0.5, bilateral ? "ONE_EXECUTION_PER_REP" : "PER_SIDE_EXECUTION"),
                factor(6, "PREFERENCE", preferred ? 1 : 0, preferred ? "EXPLICIT_PREFERENCE" : "NO_EXPLICIT_PREFERENCE"));
        return new Ranked(exercise, factors.stream().mapToInt(Factor::points).sum(), factors);
    }

    List<Candidate> alternatives(Candidate original, Collection<Candidate> eligible, Context context, Set<Long> usedInSession) {
        return eligible.stream().filter(candidate -> !usedInSession.contains(candidate.id()))
                .filter(candidate -> !Collections.disjoint(candidate.metadata().patterns(), original.metadata().patterns())
                        && candidate.metadata().articulation() == original.metadata().articulation()
                        && candidate.metadata().contractions().equals(original.metadata().contractions()))
                .map(candidate -> rank(candidate, context, Set.of(), Map.of()))
                .sorted(Comparator.comparingInt(Ranked::score).reversed().thenComparingLong(item -> item.candidate().id()))
                .limit(3).map(Ranked::candidate).toList();
    }

    private Factor factor(int index, String criterion, double score, String rationale) {
        return new Factor(criterion, (int) Math.round(100 * policy.weights.get(index) * score), rationale);
    }
}
