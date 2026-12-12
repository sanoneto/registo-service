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

    int repetitionSeconds(Item item) {
        if (item.holdSeconds() > 0) return item.holdSeconds();
        return switch (item.dose().tempo()) {
            case CONTROLLED_421 -> 7;
            case CONTROLLED_202 -> 4;
            case CONTROLLED_FAST, EXPLOSIVE_INTENT -> 3;
        };
    }
}
