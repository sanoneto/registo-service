package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level;
import com.aneto.registo_horas_service.planos.dto.Prescription.Context;
import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class PrescriptionPolicy {
    record Limits(int directSets, int totalSets, int muscleDays, int systemicDays, int minRecoveryDays,
                  int maxPercent1rm) {}

    final String version;
    final List<Integer> weights;
    final int generalWeeklySets;
    final int hypertrophyWeeklySets;
    final int highIntensityWeeklySets;
    private final List<Integer> frequencies;
    private final List<Integer> intensities;

    public PrescriptionPolicy(
            @Value("${training.prescription.version:proact-prescription-v1}") String version,
            @Value("${training.prescription.weights:25,20,20,15,10,5,5}") String weights,
            @Value("${training.prescription.general-weekly-sets:8}") int generalWeeklySets,
            @Value("${training.prescription.hypertrophy-weekly-sets:12}") int hypertrophyWeeklySets,
            @Value("${training.prescription.high-intensity-weekly-sets:10}") int highIntensityWeeklySets,
            @Value("${training.prescription.frequency-limits:3,7,2}") String frequencyLimits,
            @Value("${training.prescription.intensity-limits:85,95,80}") String intensityLimits) {
        this.weights = Arrays.stream(weights.split(",")).map(String::strip).map(Integer::parseInt).toList();
        if (version.isBlank() || this.weights.size() != 7 || this.weights.stream().anyMatch(value -> value < 0 || value > 100)
                || this.weights.stream().mapToInt(Integer::intValue).sum() != 100
                || generalWeeklySets < 1 || generalWeeklySets > 25
                || hypertrophyWeeklySets < 1 || hypertrophyWeeklySets > 25
                || highIntensityWeeklySets < 1 || highIntensityWeeklySets > 25) {
            throw new IllegalArgumentException("Política de prescrição inválida.");
        }
        this.frequencies = parseLimits(frequencyLimits, 1, 7);
        this.intensities = parseLimits(intensityLimits, 50, 95);
        if (frequencies.get(2) > frequencies.getFirst() || frequencies.getFirst() > frequencies.get(1)
                || intensities.get(2) > intensities.getFirst() || intensities.getFirst() > intensities.get(1)) {
            throw new IllegalArgumentException("Os limites de recuperação devem ser tão conservadores quanto os limites normais.");
        }
        this.version = version + "/quality-dev2/" + this.weights + "/" + generalWeeklySets + "-" + hypertrophyWeeklySets
                + "-" + highIntensityWeeklySets + "/" + frequencies + "/" + intensities;
        this.generalWeeklySets = generalWeeklySets;
        this.hypertrophyWeeklySets = hypertrophyWeeklySets;
        this.highIntensityWeeklySets = highIntensityWeeklySets;
    }

    private static List<Integer> parseLimits(String values, int min, int max) {
        var parsed = Arrays.stream(values.split(",")).map(String::strip).map(Integer::parseInt).toList();
        if (parsed.size() != 3 || parsed.stream().anyMatch(value -> value < min || value > max)) {
            throw new IllegalArgumentException("Defina três limites dentro do intervalo permitido.");
        }
        return parsed;
    }

    boolean acceptsVersion(String value, int days) {
        return version.equals(value) || (days <= 4 && frequencies.equals(List.of(3,7,2))
                && version.replace("/[3, 7, 2]/", "/[3, 4, 2]/").equals(value));
    }

    Limits limits(Context context, ProtocolRegistry.Rule rule) {
        Goal goal = context.readiness().goal();
        boolean highIntensity = switch (rule.phase()) {
            case MAXIMAL_STRENGTH, POWER -> true;
            default -> false;
        };
        int target = goal == Goal.HYPERTROPHY ? hypertrophyWeeklySets : highIntensity ? highIntensityWeeklySets : generalWeeklySets;
        int reduction = context.experience() == Level.LOW ? 2 : 0;
        boolean reduced = context.recovery() == Recovery.REDUCED;
        int direct = Math.max(1, target - reduction - (reduced ? 2 : 0));
        int frequency = reduced ? frequencies.get(2) : frequencies.getFirst();
        int systemic = reduced ? frequencies.get(2) : frequencies.get(1);
        if (!TrainingQuality.v1Profile(context) || !context.highEffortIds().isEmpty())
            systemic = Math.min(4, systemic);
        return new Limits(direct, direct + 4, frequency, systemic, reduced && highIntensity ? 3 : 2,
                reduced ? intensities.get(2) : context.experience() == Level.LOW ? intensities.getFirst() : intensities.get(1));
    }
}
