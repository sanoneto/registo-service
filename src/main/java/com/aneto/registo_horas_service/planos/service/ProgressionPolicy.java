package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Dose;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Component
public class ProgressionPolicy {
    public enum Action { HOLD, INCREASE_REPS, LOAD_REVIEW, VOLUME_REVIEW, TECHNIQUE_REVIEW, REGRESSION_REVIEW, DELOAD, SUSPEND }
    public record Decision(String version, long exerciseId, Action action, String reason, Integer nextReps,
                           Integer nextSets, BigDecimal provisionalKg) {}
    private record Exposure(Session session, List<SetRecord> sets) {
        BigDecimal kg() { return sets.getFirst().observation().actualKg(); }
        int minReps() { return sets.stream().mapToInt(item -> item.observation().actualReps()).min().orElse(0); }
    }

    private final String version;
    private final int loadStepPercent;
    private final int minExposures;

    String criteria(){
        return "Manter a dose sem histórico comparável. Para rever a progressão de cada exercício, registar pelo menos "
            + minExposures + " sessões em dias diferentes com a mesma carga e prescrição, séries completas, técnica controlada, "
            + "boa tolerância, sem sintomas e recuperação adequada. Registar RIR ≥ 2 ou RPE ≤ 8, respeitando a reserva individual. "
            + "Com a meta cumprida, avaliar mais uma repetição dentro da faixa. No limite superior, rever com o especialista "
            + "uma subida de " + loadStepPercent + "% da carga registada. Sem aumento automático da carga.";
    }

    public ProgressionPolicy(@Value("${training.progression.version:proact-progression-v1}") String version,
                             @Value("${training.progression.load-step-percent:2}") int loadStepPercent,
                             @Value("${training.progression.comparable-exposures:2}") int minExposures) {
        if (version.isBlank() || loadStepPercent < 1 || loadStepPercent > 5 || minExposures < 2 || minExposures > 4) {
            throw new IllegalArgumentException("Política de progressão inválida.");
        }
        this.version = version + "/" + loadStepPercent + "/" + minExposures;
        this.loadStepPercent = loadStepPercent;
        this.minExposures = minExposures;
    }

    public Decision assess(ProtocolRegistry.Rule phase, Dose limit, ExerciseDose target, List<Session> recent,
                           RecoveryPolicy.Assessment recovery) {
        long id = target.exerciseId();
        if (recovery.state() == RecoveryPolicy.State.SUSPEND) return decision(id, Action.SUSPEND, "SYMPTOMS_REQUIRE_REVIEW");
        if (recovery.state() == RecoveryPolicy.State.DELOAD) return decision(id, Action.DELOAD, "RECOVERY_SUPPORTS_TEMPORARY_REDUCTION");
        var exposures = recent.stream().filter(session -> phase.id().equals(session.details().protocolId()))
                .sorted(Comparator.comparing(Session::performedAt).reversed().thenComparing(Session::sessionKey))
                .map(session -> new Exposure(session, session.details().sets().stream()
                        .filter(row -> row.observation().exerciseId() == id
                                && row.observation().exerciseRevision() == target.catalogRevision()).toList()))
                .filter(exposure -> !exposure.sets().isEmpty()).toList();
        if (!exposures.isEmpty() && exposures.getFirst().sets().stream()
                .anyMatch(set -> set.observation().technique() == Technique.DEGRADED
                        || Boolean.FALSE.equals(set.observation().tolerated()))) {
            return decision(id, Action.REGRESSION_REVIEW, "TECHNIQUE_OR_TOLERANCE_WORSENED");
        }
        if (recovery.state() != RecoveryPolicy.State.READY) return decision(id, Action.HOLD, "RECOVERY_NOT_ESTABLISHED");
        if (exposures.size() < minExposures || exposures.stream().limit(minExposures)
                .anyMatch(exposure -> !comparable(exposure, target.sets()))) {
            return decision(id, Action.HOLD, "INSUFFICIENT_COMPARABLE_SESSIONS");
        }
        if (exposures.stream().limit(minExposures)
                .map(exposure -> exposure.session().performedAt().atOffset(java.time.ZoneOffset.UTC).toLocalDate())
                .distinct().count() < minExposures) {
            return decision(id, Action.HOLD, "EXPOSURES_NOT_ON_DISTINCT_DAYS");
        }
        var latest = exposures.getFirst();
        if (exposures.stream().limit(minExposures).anyMatch(exposure -> !sameDose(latest, exposure))) {
            return decision(id, Action.HOLD, "WORKLOAD_CHANGED");
        }
        if (phase.paired() || phase.phase() == OptPhase.MAXIMAL_STRENGTH) {
            return decision(id, Action.HOLD, "ADVANCED_DOSE_REQUIRES_PROFESSIONAL_ADJUSTMENT");
        }
        int attained = exposures.stream().limit(minExposures).mapToInt(Exposure::minReps).min().orElse(0);
        if (phase.phase() == OptPhase.STABILIZATION_ENDURANCE && attained >= limit.reps().max()) {
            return decision(id, Action.TECHNIQUE_REVIEW, "FOUNDATIONAL_CONTROL_READY_FOR_REVIEW");
        }
        if (phase.phase() == OptPhase.MUSCULAR_DEVELOPMENT && attained >= limit.reps().max() && latest.kg() != null
                && latest.kg().signum() > 0) {
            var suggested = latest.kg().multiply(BigDecimal.valueOf(100L + loadStepPercent)).movePointLeft(2)
                    .setScale(2, RoundingMode.DOWN);
            if (suggested.compareTo(latest.kg()) <= 0) return decision(id, Action.HOLD, "LOAD_STEP_BELOW_RESOLUTION");
            return new Decision(version, id, Action.LOAD_REVIEW, "REPEATABLE_UPPER_REPETITION_TARGET", null, null, suggested);
        }
        if (phase.phase() == OptPhase.MUSCULAR_DEVELOPMENT && exposures.size() >= 3 && target.sets() < limit.sets().max()
                && exposures.stream().limit(3).allMatch(exposure -> comparable(exposure, target.sets())
                        && sameDose(latest, exposure) && exposure.minReps() == latest.minReps())
                && attained == target.reps()) {
            return new Decision(version, id, Action.VOLUME_REVIEW, "STABLE_DOSE_ON_THREE_COMPARABLE_EXPOSURES",
                    null, target.sets() + 1, null);
        }
        if (attained >= target.reps() && target.reps() < limit.reps().max()) {
            return new Decision(version, id, Action.INCREASE_REPS, "TOLERATED_TARGET_WITH_RESERVE",
                    target.reps() + 1, null, null);
        }
        return decision(id, Action.HOLD, "MAINTAIN_CURRENT_STIMULUS");
    }

    private static boolean comparable(Exposure exposure, int sets) {
        return exposure.session().details().completion() == Completion.COMPLETE
                && exposure.session().details().observationSource() == Source.PROFESSIONAL_OBSERVED
                && exposure.sets().size() == sets && exposure.sets().stream().allMatch(row -> {
            var item = row.observation();
            return item.completed() && item.actualReps() != null && item.technique() == Technique.CONTROLLED
                    && item.symptom() == Symptom.NONE && Boolean.TRUE.equals(item.tolerated())
                    && (item.rir() != null || item.rpe() != null)
                    && (item.rir() == null || item.rir() >= 2) && (item.rpe() == null || item.rpe() <= 8);
        });
    }

    private static boolean sameDose(Exposure left, Exposure right) {
        for (int i = 0; i < left.sets().size(); i++) {
            var a = left.sets().get(i);
            var b = right.sets().get(i);
            if (!Objects.equals(a.prescribedRepsMin(), b.prescribedRepsMin()) || !Objects.equals(a.prescribedRepsMax(), b.prescribedRepsMax())
                    || !Objects.equals(a.prescribedSetsMin(), b.prescribedSetsMin())) return false;
            var kg = b.observation().actualKg();
            var otherKg = a.observation().actualKg();
            if (kg == null || otherKg == null || kg.compareTo(otherKg) != 0) return false;
        }
        return true;
    }

    Decision regression(long id) {
        return decision(id, Action.REGRESSION_REVIEW, "TECHNIQUE_OR_TOLERANCE_WORSENED");
    }

    private Decision decision(long id, Action action, String reason) {
        return new Decision(version, id, action, reason, null, null, null);
    }
}
