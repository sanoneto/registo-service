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
        var prep = session.preparation();
        return new Duration(work, rest, transitions, prep==null ? WARM_UP_SECONDS : prep.warmSeconds(),
                prep==null ? COOL_DOWN_SECONDS : prep.finish()*60);
    }

    static Plan prepare(Context context, Result generated) {
        var available = PrescriptionValidator.availability(context);
        var original = generated.plan();
        var days = original.sessions().stream().map(s -> {
            int free = available.get(s.day()) * 60 - generated.sessionSeconds().get(s.day());
            return new Session(s.day(),s.blocks(), context.mainBlockDuration() ? guidedPreparation(context, s) : preparation(context,s,free));
        }).toList();
        return new Plan(original.protocolVersion(),original.policyVersion(),days);
    }

    static PreparationTimes guidedPreparation(Context context, Session session) {
        // Independent, prescribed preparation, never spare time from the strength block.
        return preparation(context, session, 5 * 60);
    }

    int mainSeconds(Session session, Map<Long, Candidate> catalogue) {
        var work = session.blocks().stream().filter(b -> b.purpose()==Purpose.WORK).toList();
        var t = calculate(new Session(session.day(),work), catalogue);
        return t.workSeconds()+t.restSeconds()+t.transitionSeconds();
    }

    int budgetSeconds(Context context, Session session, Map<Long,Candidate> catalogue) {
        return context.mainBlockDuration() ? mainSeconds(session,catalogue) : calculate(session,catalogue).totalSeconds();
    }

    // Reserve approaches before distributing whole minutes. Do not expand low-load or recovery days.
    static PreparationTimes preparation(Context context, Session day, int spareSeconds) {
        int free = Math.max(0, spareSeconds / 60);
        int mobility = Math.min(3, (free+1)/2);
        int activation = Math.min(2, free-mobility);
        int finish = 3 + Math.min(2,free-mobility-activation);
        int general = 5;
        if (free > 7 && TrainingQuality.v1Profile(context) && context.recovery()==Recovery.NORMAL) {
            var heavy = day.blocks().stream().filter(b -> b.purpose()==Purpose.WORK)
                    .flatMap(b -> b.items().stream()).map(Item::dose)
                    .filter(d -> d.percent1rm()!=null && d.percent1rm()>=75).toList();
            if (heavy.size()>=3) {
                int extra=free-7;
                int progressive=Math.min(extra,heavy.stream().anyMatch(d -> d.percent1rm()>=80) ? 5 : 3);
                general+=progressive;
                extra-=progressive;
                int dynamic=Math.min(extra,Math.min(2,heavy.size()-2));
                mobility+=dynamic;
                activation+=Math.min(extra-dynamic,Math.min(3,heavy.size()-1));
            }
        }
        return new PreparationTimes(general,mobility,activation,finish);
    }

    static int preparedSeconds(Context context,Session day,int base,int requested) {
        var p=preparation(context,day,requested-base);
        return base+p.warmSeconds()+60*p.finish()-WARM_UP_SECONDS-COOL_DOWN_SECONDS;
    }

    // Core work is the closing complement. Attribute its entry transition to this section.
    int complementarySeconds(Session session,Map<Long,Candidate> catalogue) {
        return phaseBlockSeconds(session,catalogue,Purpose.CORE);
    }

    static int phaseBlockSeconds(Session session,Map<Long,Candidate> catalogue,Purpose purpose) {
        var calculator=new SessionDurationCalculator();
        int seconds=0;
        for (int i=0;i<session.blocks().size();i++) {
            var b=session.blocks().get(i);
            if (b.purpose()!=purpose) continue;
            var t=calculator.calculate(new Session(session.day(), java.util.List.of(b)),catalogue);
            seconds+=t.workSeconds()+t.restSeconds()+t.transitionSeconds()+(i>0?CHANGE_BLOCK_SECONDS:0);
        }
        return seconds;
    }

    // Specific preparation is optional, separate from effective sets and restricted
    // to the first two distinct loaded compound patterns. Never pad spare time.
    record Ramp(String name, int seconds) {}
    static java.util.List<Ramp> approach(Context context, Session session, Map<Long,Candidate> catalogue, int base) {
        if (!TrainingQuality.v1Profile(context) || context.recovery() != Recovery.NORMAL) return java.util.List.of();
        int remaining = context.mainBlockDuration() ? Integer.MAX_VALUE : PrescriptionValidator.availability(context).get(session.day()) * 60 - base;
        var patterns = new java.util.HashSet<Object>();
        var steps = new java.util.ArrayList<Ramp>();
        for (var block : session.blocks()) {
            if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
            var item = block.items().getFirst();
            var candidate = catalogue.get(item.dose().exerciseId());
            var m = candidate.metadata();
            if (m.articulation() != com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Articulation.MULTI_JOINT
                    || m.laterality() == Laterality.ASYMMETRIC || m.equipment().isEmpty()
                    || item.dose().percent1rm() == null || item.dose().percent1rm() < 75
                    || !java.util.Collections.disjoint(patterns,m.patterns())) continue;
            int seconds = approachSeconds(block, m.laterality());
            if (remaining < seconds) continue;
            steps.add(new Ramp(candidate.name(),seconds));
            remaining -= seconds;
            patterns.addAll(m.patterns());
            if (steps.size() == 2) break;
        }
        return steps;
    }

    private static int approachSeconds(Block block, Laterality side) {
        int work = side == Laterality.BILATERAL ? 16 : 32 + CHANGE_SIDE_SECONDS;
        return 2 * (work + block.restAfterRoundSeconds());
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
