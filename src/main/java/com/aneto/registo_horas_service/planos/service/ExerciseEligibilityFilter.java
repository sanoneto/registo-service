package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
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

    // Restrict selection in a DEV database shared with synthetic regression fixtures.
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    TechnicalCatalogue technical;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private HybridTrainingPolicy hybrid;
    private Set<Long> allowedIds;

    @org.springframework.beans.factory.annotation.Value("${training.prescription.catalog-ids:}")
    void restrictCatalogue(String ids) {
        if (ids.isBlank()) return;
        allowedIds = Arrays.stream(ids.split(",", -1)).map(Long::valueOf).collect(Collectors.toUnmodifiableSet());
    }
    public Map<Long, Candidate> eligible(Context context, ProtocolRegistry.Rule rule) {
        // Shared DEV also contains verified synthetic regression rows. Require an explicit perimeter.
        var perimeter = FitnessScope.active() ? FitnessScope.current().ids() : allowedIds;
        if (FitnessScope.policy(hybrid) != null && perimeter == null) return Map.of();
        if(technical!=null && !FitnessScope.active()) return dynamic(context,rule);
        var rows = catalogue.findAllByStateOrderByExerciseId(State.VERIFIED).stream()
                .filter(row -> perimeter == null || perimeter.contains(row.getExerciseId()))
                .filter(row -> row.getMetadata() != null && (!TrainingQuality.legacyControl(row.getExerciseId(), row.getMetadata()) || row.getRevision() == 1))
                .filter(row -> row.getState() == State.VERIFIED && row.getMetadata() != null && isEligible(row.getExerciseId(), row.getMetadata(), context, rule))
                .toList();
        var names = exercises.findAllById(rows.stream().map(row -> row.getExerciseId()).toList()).stream()
                .filter(e -> !e.isArchived()).collect(Collectors.toMap(Exercises::getId, Exercises::getName));
        var result = new LinkedHashMap<Long, Candidate>();
        rows.forEach(row -> {
            var name = names.get(row.getExerciseId());
            if (name != null) result.put(row.getExerciseId(),
                    new Candidate(row.getExerciseId(), row.getRevision(), name, row.getMetadata()));
        });
        return Collections.unmodifiableMap(result);
    }

    private Map<Long,Candidate> dynamic(Context context,ProtocolRegistry.Rule rule) {
        var index=catalogue.findAll().stream().collect(Collectors.toMap(r -> r.getExerciseId(),r -> r));
        boolean infer=FitnessScope.policy(hybrid) == null && TechnicalCatalogue.permits(context,rule);
        var proposals=infer ? technical.latest() : Map.<Long,com.fasterxml.jackson.databind.JsonNode>of();
        var pool=new TreeMap<Long,Candidate>();
        for(var e:exercises.findAll()) {
            var id=e.getId();
            var row=index.get(id);
            if(e.isArchived() || row==null || (allowedIds!=null && !allowedIds.contains(id))) continue;
            Candidate candidate;
            if(row.getState()==State.VERIFIED && row.getMetadata()!=null) {
                if(TrainingQuality.legacyControl(id,row.getMetadata()) && row.getRevision()!=1) continue;
                candidate=new Candidate(id,row.getRevision(),e.getName(),row.getMetadata());
            } else {
                if(!infer || context.highEffortIds().contains(id)) continue;
                candidate=technical.resolve(e,row,proposals.get(id));
                if(candidate==null || !candidate.metadata().goals().contains(context.readiness().goal())
                        || TrainingQuality.legacyControl(id,candidate.metadata())) continue;
            }
            if(isEligible(id,candidate.metadata(),context,rule)) pool.put(id,candidate);
        }
        return Collections.unmodifiableMap(pool);
    }

    public static Optional<String> powerObservationIssue(String protocol, Set<ProtocolRegistry.Preparation> preparation,
            Map<Long, Long> versions, ExerciseCatalogMetadataRepository metadata) {
        if (versions.isEmpty()) return Optional.empty();
        if (versions.size() > 60 || !"nasm_potencia".equals(protocol)
                || !preparation.contains(ProtocolRegistry.Preparation.FAST_FORCE_CONTROL)
                || versions.entrySet().stream().anyMatch(e -> e.getKey() == null || e.getKey() < 0
                        || e.getValue() == null || e.getValue() < 0)) {
            return Optional.of("INVALID_POWER_OBSERVATION");
        }
        if (versions.containsKey(49L)) return Optional.of("STRENGTH_ONLY_VARIANT");
        var rows = metadata.findAllById(versions.keySet());
        if (rows.size() != versions.size() || rows.stream().anyMatch(row ->
                !Objects.equals(versions.get(row.getExerciseId()), row.getRevision())
                || row.getState() != State.VERIFIED || row.getMetadata() == null
                || !supportsPhase(row.getMetadata(), OptPhase.POWER))) {
            return Optional.of("POWER_OBSERVATION_REVISION_CHANGED");
        }
        return Optional.empty();
    }

    static boolean supportsPhase(ExerciseMetadata data, OptPhase phase) {
        return data.optPhases().contains(phase)
                || data.eligibilityExtensions().stream().anyMatch(e -> e.phase() == phase);
    }

    static boolean allowed(long id, ExerciseMetadata data, OptPhase phase, Level level) {
        if (level == null || data.difficulty().ordinal() > level.ordinal()) return false;
        if ((id == 42 || id == 52) && level == Level.LOW && phase != OptPhase.STABILIZATION_ENDURANCE) return false;
        return (data.experience().contains(level) && data.optPhases().contains(phase))
                || data.eligibilityExtensions().contains(new PhaseLevel(phase, level));
    }

    static boolean roleAllowed(long id, OptPhase phase, ProtocolRegistry.Role role) {
        return id != 49 || (role != ProtocolRegistry.Role.POWER
                && (phase != OptPhase.POWER || role == ProtocolRegistry.Role.STRENGTH));
    }

    static boolean technicalReadiness(long id, Context context) {
        if (id != 44 && id != 49 && id != 150) return true;
        var ready = context.readiness();
        var recent = ready.recentSessions();
        return ready.capacity() == Capacity.INDEPENDENT
                && ready.observedPreparation().contains(ProtocolRegistry.Preparation.STABILITY_UNDER_LOAD)
                && context.experience() != Level.LOW
                && (context.recovery() == com.aneto.registo_horas_service.planos.dto.Prescription.Recovery.NORMAL
                    || (context.experience() == Level.HIGH && recent.size() >= 2
                        && recent.stream().limit(2).allMatch(OptPhasePolicy.Observation::supportsProgression)));
    }

    private boolean isEligible(long exerciseId, ExerciseMetadata data, Context context, ProtocolRegistry.Rule rule) {
        if (!technicalReadiness(exerciseId, context) || context.readiness().screening() != OptPhasePolicy.Screening.CLEARED
                || !data.functionalCapacity().contains(context.readiness().capacity())
                || !(TrainingQuality.legacyControl(exerciseId, data)
                    ? data.experience().contains(context.experience()) && data.difficulty().ordinal() <= context.experience().ordinal()
                    : allowed(exerciseId, data, rule.phase(), context.experience()))
                || Boolean.FALSE.equals(context.latestTolerated().get(exerciseId)) || data.primaryMuscles().isEmpty() || data.patterns().isEmpty()) return false;
        var check = ExerciseMetadataService.evaluate(data, context.equipment(), context.declaredConditions());
        return check.equipmentAvailable() && check.matchedRestrictions().isEmpty();
    }
}
