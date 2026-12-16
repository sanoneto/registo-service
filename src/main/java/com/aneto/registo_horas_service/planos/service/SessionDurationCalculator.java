package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Laterality;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SessionDurationCalculator {
    static final int WARM_UP_SECONDS = 300;
    static final int COOL_DOWN_SECONDS = 180;
    static final int CHANGE_BLOCK_SECONDS = 30;
    static final int CHANGE_EXERCISE_SECONDS = 15;
    static final int CHANGE_SIDE_SECONDS = 5;

    public Duration calculate(Session session, Map<Long, Candidate> catalogue) {
        int work = 0;
        int rest = 0;
        int transitions = Math.max(0, session.blocks().size() - 1) * CHANGE_BLOCK_SECONDS;
        for (int index = 0; index < session.blocks().size(); index++) {
            var block = session.blocks().get(index);
            int rounds = block.items().getFirst().dose().sets();
            for (var item : block.items()) {
                var candidate = catalogue.get(item.dose().exerciseId());
                int sides = candidate.metadata().laterality() == Laterality.BILATERAL ? 1 : 2;
                work += item.dose().sets() * item.dose().reps() * sides * repetitionSeconds(item);
                if (sides == 2) transitions += item.dose().sets() * CHANGE_SIDE_SECONDS;
            }
            int acrossPair = block.items().size() == 2 ? rounds : 0;
            transitions += (acrossPair == 0 ? 0 : 2 * acrossPair - 1) * CHANGE_EXERCISE_SECONDS;
            rest += acrossPair * block.restBetweenExercisesSeconds()
                    + (rounds - 1 + (index + 1 < session.blocks().size() ? 1 : 0)) * block.restAfterRoundSeconds();
        }
        return new Duration(work, rest, transitions, WARM_UP_SECONDS, COOL_DOWN_SECONDS);
    }

    // Specific preparation is optional, separate from effective sets and restricted
    // to the first two distinct loaded compound patterns. Never pad spare time.
    record Ramp(String name, int seconds) {}
    static java.util.List<Ramp> approach(Context context, Session session, Map<Long,Candidate> catalogue, int base) {
        if (!TrainingQuality.v1Profile(context) || context.recovery() != Recovery.NORMAL) return java.util.List.of();
        int remaining = PrescriptionValidator.availability(context).get(session.day()) * 60 - base;
        var patterns = new java.util.HashSet<Object>();
        var steps = new java.util.ArrayList<Ramp>();
        for (var block : session.blocks()) {
            if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
            var item = block.items().getFirst();
            var candidate = catalogue.get(item.dose().exerciseId());
            var m = candidate.metadata();
            if (m.articulation() != com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Articulation.MULTI_JOINT
                    || m.laterality() != Laterality.BILATERAL || m.equipment().isEmpty()
                    || item.dose().percent1rm() == null || item.dose().percent1rm() < 75
                    || !java.util.Collections.disjoint(patterns,m.patterns())) continue;
            int seconds = approachSeconds(block);
            if (remaining < seconds) break;
            steps.add(new Ramp(candidate.name(),seconds));
            remaining -= seconds;
            patterns.addAll(m.patterns());
            if (steps.size() == 2) break;
        }
        return steps;
    }

    private static int approachSeconds(Block block) {
        return 2 * (4 * 4 + block.restAfterRoundSeconds());
    }

    int repetitionSeconds(Item item) {
        if (item.holdSeconds() > 0) return item.holdSeconds();
        return switch (item.dose().tempo()) {
            case CONTROLLED_421 -> 7;
            case CONTROLLED_202 -> 4;
            case CONTROLLED_FAST, EXPLOSIVE_INTENT -> 3;
        };
    }
}
