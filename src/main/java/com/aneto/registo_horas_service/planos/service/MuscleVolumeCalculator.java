package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.util.*;

@Component
public class MuscleVolumeCalculator {
    public Map<Muscle, MuscleVolume> calculate(List<Session> sessions, Map<Long, Candidate> catalogue) {
        var counts = new EnumMap<Muscle, Map<Purpose, Counts>>(Muscle.class);
        var days = new EnumMap<Muscle, Set<DayOfWeek>>(Muscle.class);
        var indirectDays = new EnumMap<Muscle, Set<DayOfWeek>>(Muscle.class);
        for (var session : sessions) {
            for (var block : session.blocks()) {
                for (var item : block.items()) {
                    var itemMetadata = catalogue.get(item.dose().exerciseId()).metadata();
                    int sets = item.dose().sets();
                    itemMetadata.primaryMuscles().forEach(muscle -> {
                        add(counts, muscle, block.purpose(), sets, 0);
                        if (block.purpose() == Purpose.WORK || block.purpose() == Purpose.CORE) {
                            days.computeIfAbsent(muscle, ignored -> EnumSet.noneOf(DayOfWeek.class)).add(session.day());
                        }
                    });
                    // Never count a primary mover a second time as a synergist.
                    itemMetadata.secondaryMuscles().stream().filter(m -> !itemMetadata.primaryMuscles().contains(m)).forEach(muscle -> {
                        add(counts, muscle, block.purpose(), 0, sets);
                        if (block.purpose() == Purpose.WORK || block.purpose() == Purpose.CORE) {
                            indirectDays.computeIfAbsent(muscle, ignored -> EnumSet.noneOf(DayOfWeek.class)).add(session.day());
                        }
                    });
                }
            }
        }
        var result = new EnumMap<Muscle, MuscleVolume>(Muscle.class);
        counts.forEach((muscle, byPurpose) -> result.put(muscle,
                new MuscleVolume(Map.copyOf(byPurpose), days.getOrDefault(muscle, Set.of()).size(), indirectDays.getOrDefault(muscle, Set.of()).size())));
        return Collections.unmodifiableMap(result);
    }

    private void add(Map<Muscle, Map<Purpose, Counts>> counts, Muscle muscle, Purpose purpose, int direct, int indirect) {
        counts.computeIfAbsent(muscle, ignored -> new EnumMap<>(Purpose.class))
                .merge(purpose, new Counts(direct, indirect),
                        (left, right) -> new Counts(left.direct() + right.direct(), left.indirect() + right.indirect()));
    }
}
