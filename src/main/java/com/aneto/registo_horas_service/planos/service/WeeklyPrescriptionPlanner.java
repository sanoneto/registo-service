package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.service.ExerciseRanker.Ranked;
import com.aneto.registo_horas_service.planos.service.PrescriptionPolicy.Limits;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.util.*;

@Service
@RequiredArgsConstructor
public class WeeklyPrescriptionPlanner {
    record Draft(Plan plan, List<Selection> selection, List<String> issues) {}

    private final ExerciseRanker ranker;
    private final SessionDurationCalculator duration;
    private final MuscleVolumeCalculator volume;
    private final PrescriptionValidator validator;
    private final PrescriptionPolicy policy;

    Draft plan(Context context, Rule rule, Map<Long, Candidate> catalogue) {
        var limits = policy.limits(context, rule);
        var available = PrescriptionValidator.availability(context);
        int requestedDays = Math.min(available.size(), Math.min(rule.weeklyFrequency().max(), limits.systemicDays()));
        if (requestedDays < rule.weeklyFrequency().min()) return insufficient("INSUFFICIENT_AVAILABLE_DAYS");
        if (catalogue.size() < rule.sequence().size()) return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES");
        if (rule.sequence().stream().anyMatch(dose -> dose.percent1rm() != null
                && dose.percent1rm().min() > limits.maxPercent1rm())) return insufficient("PHASE_INTENSITY_INCOMPATIBLE_WITH_RECOVERY");

        var dayChoices = new ArrayList<List<DayOfWeek>>();
        var days = new ArrayList<>(available.keySet());
        int masks = 1 << days.size();
        for (int count = requestedDays; count >= rule.weeklyFrequency().min(); count--) {
            for (int mask = 1; mask < masks; mask++) {
                if (Integer.bitCount(mask) != count) continue;
                var selection = new ArrayList<DayOfWeek>();
                for (int i = 0; i < days.size(); i++) {
                    if ((mask & (1 << i)) != 0) selection.add(days.get(i));
                }
                dayChoices.add(selection);
            }
        }
        dayChoices.sort(Comparator.<List<DayOfWeek>>comparingInt(List::size).reversed()
                .thenComparing(Comparator.comparingInt((List<DayOfWeek> option) -> option.stream()
                        .mapToInt(available::get).sum()).reversed()));
        for (var choice : dayChoices) {
            var draft = construct(choice, available, context, rule, catalogue, limits);
            if (draft.plan() != null) return draft;
        }
        return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES_OR_SESSION_BUDGET");
    }

    private Draft construct(List<DayOfWeek> days, Map<DayOfWeek, Integer> available, Context context, Rule rule,
                            Map<Long, Candidate> catalogue, Limits limits) {
        var sessions = new ArrayList<Session>();
        days.forEach(day -> sessions.add(new Session(day, new ArrayList<>())));
        var selections = new ArrayList<Selection>();
        var covered = EnumSet.noneOf(Pattern.class);
        boolean added;
        do {
            added = false;
            for (var session : sessions) {
                var muscleSets = new EnumMap<Muscle, Integer>(Muscle.class);
                volume.calculate(sessions, catalogue).forEach((muscle, amounts) ->
                        muscleSets.put(muscle, amounts.byPurpose().getOrDefault(Purpose.WORK, new Counts(0, 0)).direct()));
                var used = new HashSet<Long>();
                session.blocks().forEach(block -> block.items().forEach(item -> used.add(item.dose().exerciseId())));
                var ranked = catalogue.values().stream().filter(candidate -> !used.contains(candidate.id()))
                        .map(candidate -> ranker.rank(candidate, context, covered, muscleSets))
                        .sorted(Comparator.comparingInt(Ranked::score).reversed().thenComparingLong(item -> item.candidate().id()))
                        .toList();
                var choice = choose(ranked, context, rule, sessions, session, available.get(session.day()), catalogue, limits);
                if (choice.isEmpty()) continue;
                for (var rank : choice) {
                    var exercise = rank.candidate();
                    covered.addAll(exercise.metadata().patterns());
                    selections.add(new Selection(session.day(), exercise.id(), exercise.revision(), exercise.name(),
                            rank.score(), rank.factors()));
                }
                added = true;
            }
        } while (added);
        if (sessions.stream().anyMatch(session -> session.blocks().isEmpty()) || !covered.containsAll(context.requiredPatterns())) {
            return insufficient("REQUIRED_COVERAGE_OR_MINIMUM_DOSE_UNAVAILABLE");
        }
        var immutable = sessions.stream().map(session -> new Session(session.day(), List.copyOf(session.blocks()))).toList();
        return new Draft(new Plan(rule.version(), policy.version, immutable), List.copyOf(selections), List.of());
    }

    private List<Ranked> choose(List<Ranked> ranked, Context context, Rule rule, List<Session> sessions, Session session,
                                int minutes, Map<Long, Candidate> catalogue, Limits limits) {
        if (session.blocks().size() >= 30) return List.of(); // Structural HTTP bound.
        boolean heavy = rule.phase() == OptPhase.MAXIMAL_STRENGTH || rule.phase() == OptPhase.POWER;
        for (var first : ranked) {
            if (heavy && first.candidate().metadata().articulation() != Articulation.MULTI_JOINT) continue;
            if (!rule.paired()) {
                if (tryBlock(List.of(first), rule, sessions, session, minutes, catalogue, limits)) return List.of(first);
                continue;
            }
            for (var second : ranked) {
                var a = first.candidate();
                var b = second.candidate();
                if (a.id() == b.id() || !OptPhasePolicy.compatiblePatterns(rule, a.metadata().patterns(), b.metadata().patterns())
                        || Collections.disjoint(a.metadata().primaryMuscles(), b.metadata().primaryMuscles())) continue;
                if (heavy && (!context.observedPowerVariants().contains(b.id()) || PrescriptionValidator.isIsometric(b))) continue;
                if (!heavy && b.metadata().stabilityDemand().ordinal() <= a.metadata().stabilityDemand().ordinal()) continue;
                if (tryBlock(List.of(first, second), rule, sessions, session, minutes, catalogue, limits)) return List.of(first, second);
            }
        }
        return List.of();
    }

    private boolean tryBlock(List<Ranked> choice, Rule rule, List<Session> week, Session session, int minutes,
                             Map<Long, Candidate> catalogue, Limits limits) {
        var items = new ArrayList<Item>();
        for (int i = 0; i < choice.size(); i++) {
            var candidate = choice.get(i).candidate();
            var dose = rule.sequence().get(i);
            boolean power = dose.role() == Role.POWER;
            items.add(new Item(new OptPhasePolicy.ExerciseDose(candidate.id(), candidate.revision(), dose.role(),
                    dose.sets().min(), dose.reps().min(), dose.tempo(), power ? null : dose.percent1rm().min(), power),
                    PrescriptionValidator.isIsometric(candidate) ? 7 : 0));
        }
        int rest = Math.max(rule.restAfterBlockSeconds().min(), Math.min(45, rule.restAfterBlockSeconds().max()));
        session.blocks().add(new Block(Purpose.WORK, List.copyOf(items), 0, rest));
        if (duration.calculate(session, catalogue).totalSeconds() <= minutes * 60
                && validator.volumeIssues(week, catalogue, limits).isEmpty()) return true;
        session.blocks().removeLast();
        return false;
    }

    private static Draft insufficient(String reason) { return new Draft(null, List.of(), List.of(reason)); }
}
