package com.aneto.registo_horas_service.planos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Set;

public record ExerciseMetadata(
        @NotNull @Size(max = 12) Set<@NotNull Muscle> primaryMuscles,
        @NotNull @Size(max = 12) Set<@NotNull Muscle> secondaryMuscles,
        @NotNull Set<@NotNull Pattern> patterns,
        @NotNull Set<@NotNull Plane> planes,
        @NotNull Set<@NotNull Equipment> equipment,
        @NotNull @Size(max = 12) Set<@NotEmpty Set<@NotNull Equipment>> alternativeEquipment,
        @NotNull Level difficulty,
        @NotNull Level stabilityDemand,
        @NotNull Level motorControlDemand,
        @NotNull Level impact,
        @NotNull Laterality laterality,
        @NotNull Set<@NotNull Contraction> contractions,
        @NotNull Articulation articulation,
        @NotNull Set<@NotNull OptPhase> optPhases,
        @NotNull Set<@NotNull Goal> goals,
        @NotNull Set<@NotNull Level> experience,
        @NotNull Set<@NotNull Capacity> functionalCapacity,
        @NotNull @Size(max = 20) Set<@NotNull @Valid Restriction> restrictions,
        @NotNull @Size(max = 20) Set<@NotBlank @Size(max = 300) String> references,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
        @Size(max = 15) Set<@NotNull @Valid PhaseLevel> eligibilityExtensions
) {
    public record PhaseLevel(@NotNull OptPhase phase, @NotNull Level level) {}

    public ExerciseMetadata {
        eligibilityExtensions = eligibilityExtensions == null ? Set.of() : Set.copyOf(eligibilityExtensions);
    }

    // Existing callers and JSON records keep their original eligibility.
    public ExerciseMetadata(Set<Muscle> primaryMuscles,
                            Set<Muscle> secondaryMuscles,
                            Set<Pattern> patterns,
                            Set<Plane> planes,
                            Set<Equipment> equipment,
                            Set<Set<Equipment>> alternativeEquipment,
                            Level difficulty,
                            Level stabilityDemand,
                            Level motorControlDemand,
                            Level impact,
                            Laterality laterality,
                            Set<Contraction> contractions,
                            Articulation articulation,
                            Set<OptPhase> optPhases,
                            Set<Goal> goals,
                            Set<Level> experience,
                            Set<Capacity> functionalCapacity,
                            Set<Restriction> restrictions,
                            Set<String> references) {
        this(primaryMuscles, secondaryMuscles, patterns, planes, equipment, alternativeEquipment,
                difficulty, stabilityDemand, motorControlDemand, impact, laterality, contractions, articulation,
                optPhases, goals, experience, functionalCapacity, restrictions, references, Set.of());
    }

    public ExerciseMetadata withoutExtensions() {
        return new ExerciseMetadata(primaryMuscles, secondaryMuscles, patterns, planes, equipment, alternativeEquipment,
                difficulty, stabilityDemand, motorControlDemand, impact, laterality, contractions, articulation,
                optPhases, goals, experience, functionalCapacity, restrictions, references);
    }

    public enum Muscle {
        PECTORALS, LATISSIMUS_DORSI, TRAPEZIUS, RHOMBOIDS, DELTOIDS, ROTATOR_CUFF, BICEPS, TRICEPS, FOREARMS,
        ABDOMINALS, OBLIQUES, ERECTOR_SPINAE, GLUTEALS, QUADRICEPS, HAMSTRINGS, ADDUCTORS, HIP_FLEXORS, CALVES, TIBIALIS_ANTERIOR
    }
    public enum Pattern { SQUAT, HINGE, LUNGE, HORIZONTAL_PUSH, HORIZONTAL_PULL, VERTICAL_PUSH, VERTICAL_PULL,
        ROTATION, ANTI_ROTATION, TRUNK_FLEXION, ANTI_EXTENSION, LATERAL_FLEXION, ANTI_LATERAL_FLEXION,
        CARRY, LOCOMOTION, BALANCE, MOBILITY, ISOLATION }
    public enum Plane { SAGITTAL, FRONTAL, TRANSVERSE }
    /** Display metadata only. An optional mat must never become an eligibility requirement. */
    public String equipmentForDisplay(long exerciseId) {
        if (equipment() == null) return null;
        if (!equipment().isEmpty()) return equipment().stream().map(Enum::name).sorted()
                .collect(java.util.stream.Collectors.joining(", "));
        if (alternativeEquipment() == null || !alternativeEquipment().isEmpty() || references() == null) return "";
        boolean birdDog = exerciseId == 71 && laterality() == Laterality.ALTERNATING
                && Set.of(Pattern.ANTI_EXTENSION, Pattern.ANTI_ROTATION).equals(patterns())
                && references().contains("https://www.acefitness.org/resources/everyone/exercise-library/14/bird-dog/");
        boolean sidePlank = exerciseId == 86 && laterality() == Laterality.UNILATERAL
                && Set.of(Pattern.ANTI_LATERAL_FLEXION).equals(patterns())
                && Set.of(Contraction.ISOMETRIC).equals(contractions())
                && references().contains("https://www.acefitness.org/resources/everyone/exercise-library/101/side-plank-with-straight-leg/");
        return birdDog || sidePlank ? "Peso corporal · Colchão opcional" : "";
    }

    public enum Equipment { BARBELL, DUMBBELL, KETTLEBELL, CABLE, MACHINE, BENCH, RACK, PULL_UP_BAR,
        RESISTANCE_BAND, MAT, STEP, STABILITY_BALL, MEDICINE_BALL, SUSPENSION_TRAINER, BIKE, TREADMILL, ROWER }
    public enum Level { LOW, MODERATE, HIGH }
    public enum Laterality { BILATERAL, UNILATERAL, ALTERNATING, ASYMMETRIC }
    public enum Contraction { CONCENTRIC, ECCENTRIC, ISOMETRIC }
    public enum Articulation { SINGLE_JOINT, MULTI_JOINT }
    public enum OptPhase { STABILIZATION_ENDURANCE, STRENGTH_ENDURANCE, MUSCULAR_DEVELOPMENT, MAXIMAL_STRENGTH, POWER }
    public enum Goal { MOBILITY, BALANCE, ENDURANCE, STRENGTH, HYPERTROPHY, POWER, GENERAL_FITNESS, FAT_LOSS }
    public enum Capacity { INDEPENDENT, NEEDS_ADAPTATION, NEEDS_SUPERVISION }
    public enum RestrictionAction { EXCLUDE, REQUIRE_PROFESSIONAL_REVIEW }

    public record Restriction(@NotBlank @jakarta.validation.constraints.Pattern(regexp = "[A-Z][A-Z0-9_]{1,39}") String conditionCode,
                              @NotNull RestrictionAction action,
                              @NotBlank @Size(max = 300) String rationale) {}
}
