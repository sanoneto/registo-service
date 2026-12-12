package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.Prescription.Context;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExerciseEligibilityFilter {
    public record Candidate(long id, long revision, String name, ExerciseMetadata metadata) {}

    private final ExerciseCatalogMetadataRepository catalogue;
    private final ExerciseRepository exercises;

    public Map<Long, Candidate> eligible(Context context, ProtocolRegistry.Rule rule) {
        var rows = catalogue.findAllByStateOrderByExerciseId(State.VERIFIED).stream()
                .filter(row -> row.getState() == State.VERIFIED && row.getMetadata() != null && isEligible(row.getExerciseId(), row.getMetadata(), context, rule))
                .toList();
        var names = exercises.findAllById(rows.stream().map(row -> row.getExerciseId()).toList()).stream()
                .collect(Collectors.toMap(Exercises::getId, Exercises::getName));
        var result = new LinkedHashMap<Long, Candidate>();
        rows.forEach(row -> {
            var name = names.get(row.getExerciseId());
            if (name != null) result.put(row.getExerciseId(),
                    new Candidate(row.getExerciseId(), row.getRevision(), name, row.getMetadata()));
        });
        return Collections.unmodifiableMap(result);
    }

    private boolean isEligible(long exerciseId, ExerciseMetadata data, Context context, ProtocolRegistry.Rule rule) {
        if (context.readiness().screening() != OptPhasePolicy.Screening.CLEARED
                || !data.optPhases().contains(rule.phase()) || !data.functionalCapacity().contains(context.readiness().capacity())
                || !data.experience().contains(context.experience()) || data.difficulty().ordinal() > context.experience().ordinal()
                || Boolean.FALSE.equals(context.latestTolerated().get(exerciseId)) || data.primaryMuscles().isEmpty() || data.patterns().isEmpty()) return false;
        var check = ExerciseMetadataService.evaluate(data, context.equipment(), context.declaredConditions());
        return check.equipmentAvailable() && check.matchedRestrictions().isEmpty();
    }
}
