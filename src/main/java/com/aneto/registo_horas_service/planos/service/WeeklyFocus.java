package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.modelos.WeeklyRules;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import java.util.*;

/** A preferência altera a ordem de escolha, nunca a elegibilidade ou a dose. */
final class WeeklyFocus {
    private WeeklyFocus() {}

    static List<String> missing(Context ctx, int index, Set<Muscle> muscles) {
        if (ctx.weeklyGroups() == null) return List.of();
        return ctx.weeklyGroups().get(index).stream().filter(g -> !WeeklyRules.matches(g, muscles)).toList();
    }

    static int priority(List<String> goals, Candidate candidate) {
        int score = 0;
        for (String group : goals) {
            if (WeeklyRules.matches(group, candidate.metadata().primaryMuscles())) score += 100_000;
        }
        return score;
    }

    static boolean trunk(List<String> groups) {
        return groups.contains("CORE") || groups.contains("ABDOMINAIS");
    }

    static List<String> issues(Context ctx, Plan plan, Map<Long, Candidate> pool) {
        if (ctx.weeklyGroups() == null) return List.of();
        if (!WeeklyRules.validDays(ctx.weeklyGroups(), ctx.requestedDays()) || plan.sessions().size() != ctx.requestedDays()) {
            return List.of("WEEKLY_FREQUENCY_MISMATCH");
        }
        var issues = new ArrayList<String>();
        for (int i = 0; i < plan.sessions().size(); i++) {
            Session session = plan.sessions().get(i);
            Set<Muscle> muscles = EnumSet.noneOf(Muscle.class);
            for (var block : session.blocks()) {
                if (block.purpose() != Purpose.WORK && block.purpose() != Purpose.CORE) continue;
                for (var item : block.items()) {
                    Candidate exercise = pool.get(item.dose().exerciseId());
                    if (exercise != null) muscles.addAll(exercise.metadata().primaryMuscles());
                }
            }
            for (String group : missing(ctx, i, muscles)) {
                issues.add("WEEKLY_FOCUS_MISSING:" + (i + 1) + ":" + group);
            }
        }
        return List.copyOf(issues);
    }
}
