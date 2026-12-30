package com.aneto.registo_horas_service.planos.dto;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Readiness;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.util.*;

public final class Prescription {
    private Prescription() {}

    public enum Recovery { NORMAL, REDUCED }
    public enum Purpose { WORK, WARM_UP, MOBILITY, CORE }

    public record Availability(@NotNull DayOfWeek day, @Min(20) @Max(90) int minutes) {}
    public record Context(@NotBlank String protocolId, @NotNull @Valid Readiness readiness, @NotNull Level experience,
                          @NotNull Recovery recovery, @NotNull Set<@NotNull Equipment> equipment,
                          @NotNull @Size(max = 30) Set<@NotBlank String> declaredConditions,
                          @NotEmpty @Size(max = 7) List<@NotNull @Valid Availability> availability,
                          @NotNull Set<@NotNull Pattern> requiredPatterns,
                          @NotNull @Size(max = 453) Set<@PositiveOrZero Long> preferredIds,
                          @NotNull @Size(max = 453) Map<@PositiveOrZero Long, @NotNull Boolean> latestTolerated,
                          @NotNull @Size(max = 453) Set<@PositiveOrZero Long> observedPowerVariants,
                          @Min(1) @Max(7) Integer preferredFrequency,
                          @Size(max = 453) Set<@PositiveOrZero Long> highEffortIds,
                          @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                          @Size(min = 1, max = 7) List<@NotEmpty @Size(max = 12) List<@NotBlank String>> weeklyGroups,
                          boolean mainBlockDuration) {
        public Context(String protocolId, Readiness readiness, Level experience, Recovery recovery,
                       Set<Equipment> equipment, Set<String> conditions, List<Availability> availability,
                       Set<Pattern> patterns, Set<Long> preferred, Map<Long,Boolean> tolerated, Set<Long> power,
                       Integer preferredFrequency, Set<Long> highEffortIds, List<List<String>> weeklyGroups) {
            this(protocolId, readiness, experience, recovery, equipment, conditions, availability, patterns,
                    preferred, tolerated, power, preferredFrequency, highEffortIds, weeklyGroups, false);
        }
        public Context(String protocolId, Readiness readiness, Level experience, Recovery recovery,
                       Set<Equipment> equipment, Set<String> conditions, List<Availability> availability,
                       Set<Pattern> patterns, Set<Long> preferred, Map<Long,Boolean> tolerated, Set<Long> power,
                       Integer preferredFrequency, Set<Long> highEffortIds) {
            this(protocolId, readiness, experience, recovery, equipment, conditions, availability, patterns,
                    preferred, tolerated, power, preferredFrequency, highEffortIds, null);
        }
        public Context {
            highEffortIds = highEffortIds == null ? Set.of() : Set.copyOf(highEffortIds);
        }
        public Context(String protocolId, Readiness readiness, Level experience, Recovery recovery,
                       Set<Equipment> equipment, Set<String> conditions, List<Availability> availability,
                       Set<Pattern> patterns, Set<Long> preferred, Map<Long,Boolean> tolerated, Set<Long> power,
                       Integer preferredFrequency) {
            this(protocolId, readiness, experience, recovery, equipment, conditions, availability, patterns,
                    preferred, tolerated, power, preferredFrequency, Set.of());
        }
        public Context(String protocolId, Readiness readiness, Level experience, Recovery recovery,
                       Set<Equipment> equipment, Set<String> conditions, List<Availability> availability,
                       Set<Pattern> patterns, Set<Long> preferred, Map<Long,Boolean> tolerated, Set<Long> power) {
            this(protocolId, readiness, experience, recovery, equipment, conditions, availability, patterns,
                    preferred, tolerated, power, null);
        }
        public int requestedDays() { return preferredFrequency == null ? availability.size() : preferredFrequency; }
    }

    public record Item(@NotNull @Valid ExerciseDose dose, @Min(0) @Max(120) int holdSeconds) {}
    public record Block(@NotNull Purpose purpose, @NotEmpty @Size(max = 2) List<@NotNull @Valid Item> items,
                        @Min(0) @Max(300) int restBetweenExercisesSeconds,
                        @Min(0) @Max(300) int restAfterRoundSeconds) {}
    public record Session(@NotNull DayOfWeek day, @NotEmpty @Size(max = 30) List<@NotNull @Valid Block> blocks,
                          @Valid PreparationTimes preparation) {
        public Session(DayOfWeek day, List<Block> blocks) { this(day, blocks, null); }
    }

    // Minutes, excluding the calculated load ramp. Null on legacy prescriptions.
    public record PreparationTimes(@Min(5) @Max(10) int general, @Min(0) @Max(5) int mobility,
                                   @Min(0) @Max(5) int activation, @Min(3) @Max(10) int finish) {
        public int warmSeconds() { return (general + mobility + activation) * 60; }
    }
    public record Plan(@NotBlank String protocolVersion, @NotBlank String policyVersion,
                       @NotEmpty @Size(max = 7) List<@NotNull @Valid Session> sessions) {}

    public record Duration(int workSeconds, int restSeconds, int transitionSeconds, int warmUpSeconds, int coolDownSeconds, List<String> approachExercises,
                           int complementarySeconds) {
        public Duration(int work, int rest, int transitions, int warm, int cool, List<String> approaches) {
            this(work,rest,transitions,warm,cool,approaches,0);
        }
        public Duration { approachExercises = approachExercises == null ? List.of() : List.copyOf(approachExercises); }
        public Duration(int work, int rest, int transitions, int warm, int cool) {
            this(work, rest, transitions, warm, cool, List.of());
        }
        public int totalSeconds() { return workSeconds + restSeconds + transitionSeconds + warmUpSeconds + coolDownSeconds; }
    }
    public record Counts(int direct, int indirect) {}
    public record MuscleVolume(Map<Purpose, Counts> byPurpose, int workDays, int indirectWorkDays) {}
    public record Factor(String criterion, int points, String evidence) {}
    public record Selection(DayOfWeek day, long exerciseId, long catalogRevision, String name, int score,
                            List<Factor> factors) {}
    public record Result(String status, Plan plan, Map<DayOfWeek, Integer> sessionSeconds, Map<DayOfWeek, Duration> sessionDuration,
                         Map<Muscle, MuscleVolume> muscleVolume, List<Selection> selection, List<String> issues) {}
}
