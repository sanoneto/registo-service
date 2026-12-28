package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class RecoveryPolicy {
    public static final String VERSION = "proact-recovery-v1";
    public enum State { UNKNOWN, READY, REDUCED, DELOAD, SUSPEND }

    public record Assessment(String version, State state, List<String> reasons, int recentCompletedSets,
                             Map<Muscle, Integer> directTrainingDays, Integer averageRpe, Long hoursSinceLast,
                             Integer priorCompletedSets) {}

    public Assessment assess(Instant now, List<Session> history) {
        var recent = within(now, history, 0, 7);
        var previous = within(now, history, 7, 14);
        var sets = recent.stream().flatMap(session -> session.details().sets().stream()).toList();
        var work = sets.stream().filter(item -> item.observation().completed()).toList();
        var perMuscle = new EnumMap<Muscle, Set<LocalDate>>(Muscle.class);
        recent.forEach(session -> session.details().sets().stream().filter(row -> row.observation().completed())
                .forEach(row -> row.primaryMuscles().forEach(muscle -> perMuscle.computeIfAbsent(muscle, ignored -> new HashSet<>())
                        .add(session.performedAt().atOffset(ZoneOffset.UTC).toLocalDate()))));
        var frequency = new EnumMap<Muscle, Integer>(Muscle.class);
        perMuscle.forEach((muscle, days) -> frequency.put(muscle, days.size()));
        var average = work.stream().map(row -> row.observation().rpe()).filter(Objects::nonNull).mapToInt(Integer::intValue).average();
        Integer rpe = average.isPresent() ? (int) Math.round(average.getAsDouble()) : null;
        Long hours = history.stream().map(Session::performedAt).filter(time -> !time.isAfter(now)).max(Comparator.naturalOrder())
                .map(time -> Duration.between(time, now).toHours()).orElse(null);
        Integer previousSets = previous.isEmpty() ? null : (int) previous.stream().flatMap(row -> row.details().sets().stream())
                .filter(row -> row.observation().completed()).count();

        boolean concerning = sets.stream().anyMatch(row -> row.observation().symptom() == Symptom.REQUIRES_REVIEW)
                || recent.stream().map(session -> session.details().checkIn()).filter(Objects::nonNull)
                .anyMatch(check -> Boolean.TRUE.equals(check.functionalLimitation()));

        boolean lowRecovery = recent.stream().limit(2).map(session -> session.details().checkIn()).filter(Objects::nonNull)
                .anyMatch(check -> (check.fatigue() != null && check.fatigue() >= 4)
                        || (check.sleepQuality() != null && check.sleepQuality() <= 2)
                        || (check.soreness() != null && check.soreness() >= 4));

        long incomplete = recent.stream().limit(3).filter(session -> session.details().completion() == Completion.INCOMPLETE).count();
        return classify(recent.isEmpty(), concerning, lowRecovery, incomplete, hours, rpe, previousSets,
                work.size(), frequency, performanceDeclined(recent));
    }

    static Assessment classify(boolean empty, boolean concerning, boolean lowRecovery, long incomplete,
            Long hours, Integer rpe, Integer previousSets, int workSets, Map<Muscle, Integer> frequency,
            boolean declined) {
        var reasons = new LinkedHashSet<String>();
        if (concerning) reasons.add("SUSPEND_AND_SEEK_PROFESSIONAL_REVIEW");
        if (lowRecovery) reasons.add("OBSERVED_RECOVERY_FLAGS");
        if (incomplete > 0) reasons.add("RECENT_INCOMPLETE_SESSION");
        if (hours != null && hours < 24) reasons.add("SHORT_RECOVERY_INTERVAL");
        if (rpe != null && rpe >= 9) reasons.add("HIGH_RECORDED_EFFORT");
        if (previousSets != null && previousSets > 0 && workSets * 4 > previousSets * 5) reasons.add("RECENT_VOLUME_INCREASE");
        if (declined) reasons.add("COMPARABLE_PERFORMANCE_DECLINE");

        boolean repeatedStress = incomplete >= 2 || (lowRecovery && reasons.size() >= 2);
        State state = concerning ? State.SUSPEND : empty ? State.UNKNOWN : repeatedStress ? State.DELOAD
                : reasons.isEmpty() ? State.READY : State.REDUCED;
        if (state == State.UNKNOWN) reasons.add("RECENT_HISTORY_UNAVAILABLE");
        return new Assessment(VERSION, state, List.copyOf(reasons), workSets, Map.copyOf(frequency), rpe, hours, previousSets);
    }

    private static boolean performanceDeclined(List<Session> recent) {
        if (recent.size() < 2) return false;
        var last = comparableSets(recent.get(0));
        var prior = comparableSets(recent.get(1));
        return last.entrySet().stream().anyMatch(item -> {
            var previous = prior.get(item.getKey());
            var current = item.getValue();
            return previous != null && previous.actualKg() != null && current.actualKg() != null
                    && current.actualKg().compareTo(previous.actualKg()) == 0 && current.actualReps() != null
                    && previous.actualReps() != null && current.actualReps() + 2 <= previous.actualReps();
        });
    }

    private static Map<String, SetInput> comparableSets(Session session) {
        return session.details().sets().stream().map(SetRecord::observation)
                .collect(Collectors.toMap(row -> row.exerciseId() + ":" + row.exerciseRevision() + ":" + row.set(), row -> row));
    }

    private static List<Session> within(Instant now, List<Session> sessions, int fromDays, int toDays) {
        Instant start = now.minus(Duration.ofDays(toDays));
        Instant end = now.minus(Duration.ofDays(fromDays));
        return sessions.stream().filter(session -> session.performedAt().isAfter(start) && !session.performedAt().isAfter(end))
                .sorted(Comparator.comparing(Session::performedAt).reversed().thenComparing(Session::sessionKey)).toList();
    }
}
