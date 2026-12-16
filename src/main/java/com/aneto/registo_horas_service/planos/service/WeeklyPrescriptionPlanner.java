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
        if (context.requestedDays() > available.size()) return insufficient("INSUFFICIENT_AVAILABLE_DAYS");
        int requestedDays = Math.min(context.requestedDays(), Math.min(rule.weeklyFrequency().max(), limits.systemicDays()));
        if (requestedDays < rule.weeklyFrequency().min()) return insufficient("INSUFFICIENT_AVAILABLE_DAYS");
        if (catalogue.values().stream().filter(c -> !TrainingQuality.core(c.id(), c.metadata())).count() < rule.sequence().size()) return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES");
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
                .thenComparing(Comparator.comparingInt(TrainingQuality::minimumGap).reversed())
                .thenComparing(Comparator.comparingInt((List<DayOfWeek> option) -> option.stream()
                        .mapToInt(available::get).sum()).reversed()));
        if (TrainingQuality.v1Profile(context) && context.recovery() == Recovery.NORMAL
                && context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())) {
            var optimized = compareWeeks(dayChoices, available, context, rule, catalogue, limits);
            if (optimized != null) return optimized;
        }
        Draft fallback = null;
        for (var choice : dayChoices) {
            var draft = construct(choice, available, context, rule, catalogue, limits, 0, false, false);
            if (draft.plan() == null) continue;
            if (fallback == null) fallback = draft;
            // Do not reserve a separate visit for one isolated movement if a spaced split covers more.
            if (rule.phase() != OptPhase.MUSCULAR_DEVELOPMENT || draft.plan().sessions().stream()
                    .allMatch(day -> day.blocks().stream().filter(b -> b.purpose() == Purpose.WORK).count() >= 2))
                return draft;
        }
        if (fallback != null) return fallback;
        // A high scoring repeat can take the last slot needed by an obligatory pattern.
        // Retry only failed OPT 3 weeks. Same dose, rest, safety and recovery checks.
        if (TrainingQuality.v1Profile(context) && context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())) {
            for (var daysOption : dayChoices) {
                var compact = construct(daysOption, available, context, rule, catalogue, limits, 0, false, true);
                if (compact.plan()!=null && validator.validate(context,compact.plan(),rule,catalogue).isEmpty())
                    return compact;
            }
        }
        return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES_OR_SESSION_BUDGET");
    }

    // Internal ranking only. Never change the allowed dose, volume, recovery or equipment.
    // Compare schedules at the highest feasible frequency first. Rotating the starting day
    // avoids spending a whole muscle budget on the first adjacent pair of weekdays.
    private Draft compareWeeks(List<List<DayOfWeek>> choices, Map<DayOfWeek,Integer> available,
                               Context context, Rule rule, Map<Long,Candidate> catalogue, Limits limits) {
        Draft best = null;
        int score = Integer.MIN_VALUE;
        for (var days : choices) {
            if (best != null && days.size() < best.plan().sessions().size()) break;
            for (int pass = 0; pass < days.size() * 3; pass++) {
                var draft = construct(days, available, context, rule, catalogue, limits,
                        pass % days.size(), pass >= days.size(), pass >= 2 * days.size());
                if (draft.plan() == null) continue;
                var week = draft.plan().sessions();
                var totals = volume.calculate(week, catalogue);
                if (week.stream().noneMatch(d -> d.blocks().stream().anyMatch(b -> b.purpose()==Purpose.CORE))
                        || direct(totals, Muscle.HAMSTRINGS) == 0) continue;
                int value = quality(week, totals, limits, draft.selection(), context, catalogue, available);
                if (value > score && validator.validate(context,draft.plan(),rule,catalogue).isEmpty()) {
                    best = draft;
                    score = value;
                }
            }
        }
        return best;
    }

    private static int direct(Map<Muscle, MuscleVolume> totals, Muscle muscle) {
        var entry = totals.get(muscle);
        return entry == null ? 0 : entry.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0)).direct();
    }

    private static boolean spinalDemand(Candidate candidate) {
        return candidate.metadata().primaryMuscles().contains(Muscle.ERECTOR_SPINAE)
                || candidate.metadata().secondaryMuscles().contains(Muscle.ERECTOR_SPINAE);
    }

    private int quality(List<Session> week, Map<Muscle, MuscleVolume> totals, Limits limits,
                        List<Selection> selection, Context context, Map<Long,Candidate> catalogue,
                        Map<DayOfWeek,Integer> available) {
        int value = 0;
        // Diminishing benefit for major movers, without demanding isolation of every synergist.
        for (var m : List.of(Muscle.PECTORALS, Muscle.LATISSIMUS_DORSI, Muscle.DELTOIDS,
                Muscle.QUADRICEPS, Muscle.GLUTEALS, Muscle.HAMSTRINGS)) {
            int sets = direct(totals,m);
            value += Math.min(sets,6)*6 + Math.min(sets,Math.min(10,limits.directSets()))*2;
            if (sets > 0 && totals.get(m).workDays() >= 2) value += 5;
        }
        int shortest = 100;
        int usage = 0;
        for (var day : week) {
            long demands = day.blocks().stream().filter(b -> b.purpose()==Purpose.WORK)
                    .flatMap(b -> b.items().stream())
                    .filter(i -> spinalDemand(catalogue.get(i.dose().exerciseId()))).count();
            value -= (int) Math.max(0, demands - 1) * 25;
            int share = duration.calculate(day,catalogue).totalSeconds()*100/(60*available.get(day.day()));
            usage += Math.min(85,share);
            shortest = Math.min(shortest,share);
            if (day.blocks().stream().filter(b -> b.purpose()==Purpose.WORK).count() < 2) value -= 50;
        }
        return value + Math.min(85,shortest)/2 + usage/week.size()/2
                + (int) selection.stream().filter(s -> context.preferredIds().contains(s.exerciseId())).count()*5;
    }

    private Draft construct(List<DayOfWeek> days, Map<DayOfWeek, Integer> available, Context context, Rule rule,
                            Map<Long, Candidate> catalogue, Limits limits, int offset, boolean reserveVolume, boolean timeAware) {
        var sessions = new ArrayList<Session>();
        days.forEach(day -> sessions.add(new Session(day, new ArrayList<>())));
        var selections = new ArrayList<Selection>();
        var covered = EnumSet.noneOf(Pattern.class);
        boolean added;
        do {
            added = false;
            // Once the main patterns are represented, allocate additional work to lighter days first.
            var allocation = new ArrayList<>(sessions);
            Collections.rotate(allocation, -offset);
            if (context.readiness().goal() == Goal.HYPERTROPHY
                    && covered.containsAll(TrainingQuality.coveragePatterns())) {
                allocation.sort(Comparator.comparingInt(day -> day.blocks().stream()
                        .flatMap(block -> block.items().stream()).mapToInt(item -> item.dose().sets()).sum()));
            }
            // Try a second allocation using actual time, including unilateral work and rests.
            if (timeAware) allocation.sort(Comparator.comparingDouble(s ->
                    (double) duration.calculate(s,catalogue).totalSeconds()/available.get(s.day())));
            for (var session : allocation) {
                var muscleSets = new EnumMap<Muscle, Integer>(Muscle.class);
                volume.calculate(sessions, catalogue).forEach((muscle, amounts) ->
                        muscleSets.put(muscle, amounts.byPurpose().getOrDefault(Purpose.WORK, new Counts(0, 0)).direct()));
                var used = new HashSet<Long>();
                session.blocks().forEach(block -> block.items().forEach(item -> used.add(item.dose().exerciseId())));
                var dayPatterns = EnumSet.noneOf(Pattern.class);
                used.forEach(id -> dayPatterns.addAll(catalogue.get(id).metadata().patterns()));
                // Spread overlapping presses before allocating additional work for the same chain.
                boolean splitPresses = rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT
                        && TrainingQuality.minimumGap(days) >= limits.minRecoveryDays()
                        && TrainingQuality.press(dayPatterns);
                boolean coverFirst = timeAware && !reserveVolume;
                var ranked = catalogue.values().stream()
                        .filter(c -> !coverFirst || c.metadata().patterns().stream()
                            .anyMatch(p -> context.requiredPatterns().contains(p) && !covered.contains(p)))
                        .filter(candidate -> !splitPresses || !TrainingQuality.press(candidate.metadata().patterns())).filter(candidate -> !used.contains(candidate.id()) && !TrainingQuality.core(candidate.id(), candidate.metadata()))
                        .filter(candidate -> rule.phase() != OptPhase.MUSCULAR_DEVELOPMENT || used.stream()
                                .map(catalogue::get).noneMatch(other -> redundant(candidate, other)))
                        .filter(candidate -> rule.paired() || !"nasm_estabilizacao".equals(rule.id())
                                || !dayPatterns.containsAll(candidate.metadata().patterns()))
                        .map(candidate -> ranker.rank(candidate, context, covered, muscleSets))
                        .sorted(Comparator.comparingInt((Ranked item) -> item.score()
                                - (coverFirst && item.candidate().metadata().laterality()!=Laterality.BILATERAL ? 10000 : 0)
                                - (timeAware ? 120 * item.candidate().metadata().primaryMuscles().stream()
                                    .mapToInt(m -> muscleSets.getOrDefault(m,0)).max().orElse(0) : 0)
                                - (reserveVolume && spinalDemand(item.candidate()) ? 900 : 0)
                                - (reserveVolume && selections.stream().anyMatch(s -> s.exerciseId()==item.candidate().id()) ? 350 : 0)).reversed().thenComparingLong(item -> item.candidate().id()))
                        .toList();
                var choice = choose(ranked, context, rule, sessions, session, available.get(session.day()), catalogue, limits, reserveVolume);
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
        var coreOrder = new ArrayList<>(sessions);
        if (timeAware) coreOrder.sort(Comparator.comparingDouble(s ->
                (double) duration.calculate(s,catalogue).totalSeconds()/available.get(s.day())));
        TrainingQuality.addCore(context, rule, catalogue, coreOrder, selections, available, limits, duration, validator);
        if (rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT && context.readiness().goal() == Goal.HYPERTROPHY
                && context.recovery() == Recovery.NORMAL && sessions.size() >= 3)
            distributeWork(sessions, selections, available, catalogue, limits);
        if (reserveVolume && rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT)
            restoreTargetSets(context, rule, sessions, available, catalogue, limits);
        var immutable = sessions.stream().map(session -> new Session(session.day(), List.copyOf(session.blocks()))).toList();
        return new Draft(new Plan(rule.version(), policy.version, immutable), List.copyOf(selections), List.of());
    }


    private record Move(Session from, Session to, Block block, int gain) {}

    private static int workSets(Session day) {
        return day.blocks().stream().filter(b -> b.purpose() == Purpose.WORK)
                .mapToInt(b -> b.items().getFirst().dose().sets()).sum();
    }

    // Reserve capacity for movement coverage first. Restore only the individual target,
    // never extending demanding work or filling spare minutes for their own sake.
    private void restoreTargetSets(Context context, Rule rule, List<Session> week,
                                   Map<DayOfWeek,Integer> available, Map<Long,Candidate> catalogue, Limits limits) {
        var ordered = new ArrayList<>(week);
        ordered.sort(Comparator.comparingInt(s -> duration.calculate(s, catalogue).totalSeconds()));
        for (var session : ordered) {
            var blocks = session.blocks();
            for (int i = 0; i < blocks.size(); i++) {
                var block = blocks.get(i);
                if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
                var item = block.items().getFirst();
                var d = item.dose();
                var c = catalogue.get(d.exerciseId());
                if (context.highEffortIds().contains(c.id()) || spinalDemand(c)
                        || d.sets() >= TrainingQuality.dose(context,rule,c,limits).sets()) continue;
                var totals = volume.calculate(week, catalogue);
                if (c.metadata().primaryMuscles().stream().anyMatch(m -> direct(totals,m) >= 10)) continue;
                var adjusted = new OptPhasePolicy.ExerciseDose(c.id(), c.revision(), d.role(), d.sets()+1,
                        d.reps(), d.tempo(), d.percent1rm(), false);
                blocks.set(i, new Block(Purpose.WORK, List.of(new Item(adjusted, item.holdSeconds())),
                        0, block.restAfterRoundSeconds()));
                if (duration.calculate(session, catalogue).totalSeconds() > available.get(session.day()) * 60
                        || !validator.volumeIssues(week,catalogue,limits).isEmpty()) blocks.set(i,block);
            }
        }
    }

    private int load(Session session,Map<Long,Candidate> catalogue,Map<DayOfWeek,Integer> available) {
        return duration.calculate(session,catalogue).totalSeconds()*1000/(60*available.get(session.day()));
    }
    // Time breaks ties on set balance. Bound moves because final rests can vary by ordering.
    private void distributeWork(List<Session> week, List<Selection> selections, Map<DayOfWeek,Integer> available,
                                Map<Long,Candidate> catalogue, Limits limits) {
        for (int moves=0; moves<week.size()*3; moves++) {
            Move best = null;
            var baseline = volume.calculate(week, catalogue);
            for (var from : week) {
                if (from.blocks().stream().filter(b -> b.purpose() == Purpose.WORK).count() <= 2) continue;
                for (var block : from.blocks()) {
                    if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
                    var dose = block.items().getFirst().dose();
                    var candidate = catalogue.get(dose.exerciseId());
                    for (var to : week) {
                        int gain = dose.sets() * (workSets(from) - workSets(to) - dose.sets());
                        if (gain < 0 || to.blocks().size() >= 30) continue;
                        if (to.blocks().stream().flatMap(b -> b.items().stream())
                                .anyMatch(i -> redundant(candidate, catalogue.get(i.dose().exerciseId())))) continue;
                        var trial = new ArrayList<>(week);
                        var left = new ArrayList<>(from.blocks());
                        left.remove(block);
                        var right = new ArrayList<>(to.blocks());
                        right.addFirst(block);
                        var next = new Session(to.day(), right);
                        trial.set(week.indexOf(from), new Session(from.day(), left));
                        trial.set(week.indexOf(to), next);
                        int oldGap = Math.abs(load(from,catalogue,available)-load(to,catalogue,available));
                        int newGap = Math.abs(load(trial.get(week.indexOf(from)),catalogue,available)-load(next,catalogue,available));
                        gain = gain*1001 + oldGap - newGap;
                        if (gain <= (best == null ? 0 : best.gain())) continue;
                        if (duration.calculate(next, catalogue).totalSeconds() <= available.get(to.day()) * 60
                                && validator.volumeIssues(trial, catalogue, limits).isEmpty()
                                && volume.calculate(trial, catalogue).entrySet().stream().allMatch(entry ->
                                    entry.getValue().workDays() >= baseline.get(entry.getKey()).workDays()))
                            best = new Move(from, to, block, gain);
                    }
                }
            }
            if (best == null) return;
            var move = best;
            move.from().blocks().remove(move.block());
            move.to().blocks().addFirst(move.block());
            long id = move.block().items().getFirst().dose().exerciseId();
            selections.replaceAll(v -> v.day() == move.from().day() && v.exerciseId() == id
                    ? new Selection(move.to().day(), id, v.catalogRevision(), v.name(), v.score(), v.factors()) : v);
        }
    }

    static boolean redundant(Candidate next, Candidate previous) {
        var a = next.metadata();
        var b = previous.metadata();
        return a.patterns().equals(b.patterns()) && a.primaryMuscles().equals(b.primaryMuscles());
    }

    private List<Ranked> choose(List<Ranked> ranked, Context context, Rule rule, List<Session> sessions, Session session,
                                int minutes, Map<Long, Candidate> catalogue, Limits limits, boolean reserveVolume) {
        if (session.blocks().size() >= 30) return List.of(); // Structural HTTP bound.
        boolean heavy = rule.phase() == OptPhase.MAXIMAL_STRENGTH || rule.phase() == OptPhase.POWER;
        for (var first : ranked) {
            if (heavy && first.candidate().metadata().articulation() != Articulation.MULTI_JOINT) continue;
            if (!rule.paired()) {
                if (tryBlock(context, List.of(first), rule, sessions, session, minutes, catalogue, limits, reserveVolume)) return List.of(first);
                continue;
            }
            for (var second : ranked) {
                var a = first.candidate();
                var b = second.candidate();
                if (!compatiblePair(a,b,rule,context)) continue;
                if (tryBlock(context, List.of(first, second), rule, sessions, session, minutes, catalogue, limits, reserveVolume)) return List.of(first, second);
            }
        }
        return List.of();
    }

    static boolean compatiblePair(Candidate a, Candidate b, Rule rule, Context context) {
        if (a.id() == b.id() || !OptPhasePolicy.compatiblePatterns(rule, a.metadata().patterns(), b.metadata().patterns())
                || Collections.disjoint(a.metadata().primaryMuscles(), b.metadata().primaryMuscles())) return false;
        if (rule.phase()==OptPhase.POWER)
            return a.metadata().articulation()==Articulation.MULTI_JOINT
                    && ExerciseEligibilityFilter.roleAllowed(b.id(), rule.phase(), Role.POWER)
                    && context.observedPowerVariants().contains(b.id()) && !PrescriptionValidator.isIsometric(b);
        return b.metadata().stabilityDemand().ordinal()>a.metadata().stabilityDemand().ordinal();
    }

    private boolean tryBlock(Context context, List<Ranked> choice, Rule rule, List<Session> week, Session session, int minutes,
                             Map<Long, Candidate> catalogue, Limits limits, boolean reserveVolume) {
        var profile = TrainingQuality.dose(context, rule, choice.getFirst().candidate(), limits);
        if (reserveVolume && profile.sets() > rule.sequence().getFirst().sets().min())
            profile = new TrainingQuality.Target(rule.sequence().getFirst().sets().min(), profile.repetitions(),
                    profile.increase(), profile.rest());
        if (append(profile, choice, rule, week, session, minutes, catalogue, limits)) return true;
        var minimum = rule.sequence().getFirst();
        var compact = new TrainingQuality.Target(minimum.sets().min(), minimum.reps().min(), 0, profile.rest());
        return !profile.equals(compact) && append(compact, choice, rule, week, session, minutes, catalogue, limits);
    }

    private boolean append(TrainingQuality.Target profile, List<Ranked> choice, Rule rule, List<Session> week,
                           Session session, int minutes, Map<Long, Candidate> catalogue, Limits limits) {
        var items = new ArrayList<Item>();
        for (int i = 0; i < choice.size(); i++) {
            var candidate = choice.get(i).candidate();
            var dose = rule.sequence().get(i);
            boolean power = dose.role() == Role.POWER;
            items.add(new Item(new OptPhasePolicy.ExerciseDose(candidate.id(), candidate.revision(), dose.role(),
                    profile.sets(), TrainingQuality.reps(dose, profile), dose.tempo(), power ? null : TrainingQuality.intensity(dose, profile), power),
                    PrescriptionValidator.isIsometric(candidate) ? 7 : 0));
        }
        int rest = profile.rest();
        session.blocks().add(new Block(Purpose.WORK, List.copyOf(items), 0, rest));
        if (duration.calculate(session, catalogue).totalSeconds() <= minutes * 60
                && validator.volumeIssues(week, catalogue, limits).isEmpty()) return true;
        session.blocks().removeLast();
        return false;
    }

    private static Draft insufficient(String reason) { return new Draft(null, List.of(), List.of(reason)); }
}
