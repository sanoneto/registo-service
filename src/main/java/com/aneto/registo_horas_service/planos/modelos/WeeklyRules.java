package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;

import java.util.*;

import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle.*;

/** Vocabulário comum ao pedido, seleção automática e validação da revisão profissional. */
public final class WeeklyRules {
    private WeeklyRules() {}

    private static final Map<String, Set<Muscle>> TARGETS = Map.ofEntries(
            Map.entry("PERNAS", Set.of(QUADRICEPS, HAMSTRINGS, ADDUCTORS, CALVES)),
            Map.entry("GLUTEOS", Set.of(GLUTEALS)),
            Map.entry("QUADRICEPS", Set.of(QUADRICEPS)),
            Map.entry("POSTERIORES", Set.of(HAMSTRINGS)),
            Map.entry("GEMEOS", Set.of(CALVES)),
            Map.entry("PEITO", Set.of(PECTORALS)),
            Map.entry("COSTAS", Set.of(LATISSIMUS_DORSI, TRAPEZIUS, RHOMBOIDS, ERECTOR_SPINAE)),
            Map.entry("OMBROS", Set.of(DELTOIDS)),
            Map.entry("BICEPS", Set.of(BICEPS)),
            Map.entry("TRICEPS", Set.of(TRICEPS)),
            Map.entry("CORE", Set.of(ABDOMINALS, OBLIQUES)),
            Map.entry("ABDOMINAIS", Set.of(ABDOMINALS)));

    public static boolean matches(String group, Set<Muscle> muscles) {
        return !Collections.disjoint(TARGETS.get(group), muscles);
    }

    public static boolean validDays(List<List<String>> days, int count) {
        if (count < 1 || count > 7 || days == null || days.size() != count) return false;
        for (var groups : days) {
            if (groups == null || groups.isEmpty() || groups.size() > TARGETS.size()
                    || groups.stream().anyMatch(group -> group == null || !TARGETS.containsKey(group))
                    || new HashSet<>(groups).size() != groups.size()) return false;
        }
        return true;
    }

    public static void validate(UserProfileRequest request) {
        if (request == null || request.getWeeklyPreferences() == null) return;
        var week = request.getWeeklyPreferences();
        Integer count = request.getFrequencyPerWeek();
        boolean cardio = request.getPrescriptionIntake() != null && request.getPrescriptionIntake().goal() == Goal.FAT_LOSS;
        if (count == null || count > 7 || count < (cardio ? 3 : 1)
                || !validDays(week.days(), cardio ? count - 1 : count)) {
            throw new IllegalArgumentException("Escolha os grupos de cada sessão de força, sem repetir grupos no mesmo dia.");
        }
        if (week.notes() != null && (week.notes().length() > 300 || week.notes().chars().anyMatch(
                c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t'))) {
            throw new IllegalArgumentException("Indique as preferências em texto simples até 300 caracteres.");
        }
    }
}
