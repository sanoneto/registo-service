package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase.*;

@Component
public class ProtocolRegistry {
    public static final String VERSION = "nasm-opt-proact-v1";
    public static final String NASM_MODEL = "https://www.nasm.org/certified-personal-trainer/the-opt-model";
    public static final String NASM_PERIODIZATION = "https://www.nasm.org/resource-center/blog/training/periodization-training-simplified-a-strategic-guide";
    public static final String NASM_SUPERSETS = "https://www.nasm.org/content/dam/nasm/docs/nasmlibraries/pdf/supersets-lift-weight-to-lose-weight.pdf#page=1";
    public static final String NASM_STRENGTH = "https://blog.nasm.org/hubfs/Fall%202017%20American%20Fitness%20Magazine.pdf#page=50";

    public enum Role { CONTROL, STRENGTH, STABILITY, POWER }
    public enum Tempo { CONTROLLED_421, CONTROLLED_202, CONTROLLED_FAST, EXPLOSIVE_INTENT }
    public enum Intensity { PERCENT_OF_VARIANT_1RM, LOW_LOAD_HIGH_VELOCITY }
    public enum Preparation { FOUNDATIONAL_CONTROL, STABILITY_UNDER_LOAD, REPEATED_TOLERANCE,
        HEAVY_LOAD_TECHNIQUE, FAST_FORCE_CONTROL }

    public record Range(int min, int max) {
        public boolean contains(int value) { return value >= min && value <= max; }
    }

    public record Dose(Role role, Range sets, Range reps, Intensity intensity, Range percent1rm, Tempo tempo) {}

    public record Rule(OptPhase phase, String id, String label, String version, Set<Goal> goals,
                       List<Dose> sequence, Range restAfterBlockSeconds, Range weeklyFrequency,
                       Set<Preparation> preparation, List<String> nasmSources) {
        public boolean paired() { return sequence.size() == 2; }
    }

    private static final List<Rule> RULES = List.of(
            rule(STABILIZATION_ENDURANCE, "nasm_estabilizacao", "Stabilization Endurance",
                    Set.of(Goal.BALANCE, Goal.GENERAL_FITNESS, Goal.ENDURANCE, Goal.MOBILITY),
                    List.of(dose(Role.CONTROL, 1, 3, 12, 20, 50, 70, Tempo.CONTROLLED_421)),
                    range(0, 90), range(2, 3), Set.of(Preparation.FOUNDATIONAL_CONTROL), NASM_PERIODIZATION),
            rule(STRENGTH_ENDURANCE, "nasm_resistencia_forca", "Strength Endurance",
                    Set.of(Goal.ENDURANCE, Goal.STRENGTH, Goal.GENERAL_FITNESS),
                    List.of(dose(Role.STRENGTH, 2, 4, 8, 12, 70, 80, Tempo.CONTROLLED_202),
                            dose(Role.STABILITY, 2, 4, 8, 12, 50, 70, Tempo.CONTROLLED_421)),
                    range(0, 60), range(2, 3),
                    Set.of(Preparation.FOUNDATIONAL_CONTROL, Preparation.STABILITY_UNDER_LOAD), NASM_SUPERSETS),
            rule(MUSCULAR_DEVELOPMENT, "nasm_hipertrofia", "Muscular Development",
                    Set.of(Goal.HYPERTROPHY),
                    List.of(dose(Role.STRENGTH, 3, 5, 6, 12, 75, 85, Tempo.CONTROLLED_202)),
                    range(60, 90), range(2, 4),
                    Set.of(Preparation.FOUNDATIONAL_CONTROL, Preparation.REPEATED_TOLERANCE), NASM_STRENGTH),
            rule(MAXIMAL_STRENGTH, "nasm_forca_maxima", "Maximal Strength",
                    Set.of(Goal.STRENGTH),
                    List.of(dose(Role.STRENGTH, 4, 6, 1, 5, 85, 100, Tempo.CONTROLLED_FAST)),
                    range(180, 300), range(2, 3),
                    Set.of(Preparation.FOUNDATIONAL_CONTROL, Preparation.REPEATED_TOLERANCE,
                            Preparation.HEAVY_LOAD_TECHNIQUE), NASM_STRENGTH),
            rule(POWER, "nasm_potencia", "Power", Set.of(Goal.POWER),
                    List.of(dose(Role.STRENGTH, 3, 5, 1, 5, 85, 100, Tempo.CONTROLLED_FAST),
                            new Dose(Role.POWER, range(3, 5), range(8, 10), Intensity.LOW_LOAD_HIGH_VELOCITY,
                                    null, Tempo.EXPLOSIVE_INTENT)),
                    range(120, 300), range(2, 3),
                    Set.of(Preparation.FOUNDATIONAL_CONTROL, Preparation.REPEATED_TOLERANCE,
                            Preparation.HEAVY_LOAD_TECHNIQUE, Preparation.FAST_FORCE_CONTROL), NASM_MODEL)
    );

    public List<Rule> rules() { return RULES; }

    public Rule require(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Escolha explicitamente uma fase NASM OPT.");
        return RULES.stream().filter(rule -> rule.id().equalsIgnoreCase(id.strip())
                        || rule.phase().name().equalsIgnoreCase(id.strip())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Protocolo NASM OPT desconhecido."));
    }

    public Rule forPhase(OptPhase phase) {
        return RULES.stream().filter(rule -> rule.phase() == phase).findFirst().orElseThrow();
    }

    private static Rule rule(OptPhase phase, String id, String label, Set<Goal> goals, List<Dose> sequence,
                             Range rest, Range frequency, Set<Preparation> preparation, String source) {
        return new Rule(phase, id, label, VERSION, goals, sequence, rest, frequency, preparation,
                source.equals(NASM_MODEL) ? List.of(NASM_MODEL) : List.of(NASM_MODEL, source));
    }

    private static Range range(int min, int max) { return new Range(min, max); }

    private static Dose dose(Role role, int minSets, int maxSets, int minReps, int maxReps,
                             int minLoad, int maxLoad, Tempo tempo) {
        return new Dose(role, range(minSets, maxSets), range(minReps, maxReps),
                Intensity.PERCENT_OF_VARIANT_1RM, range(minLoad, maxLoad), tempo);
    }
}
