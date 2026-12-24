package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PrescriptionOrchestrator {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private HybridTrainingPolicy hybrid;
    private final ProtocolRegistry registry;
    private final OptPhasePolicy optPolicy;
    private final ExerciseEligibilityFilter eligibility;
    private final WeeklyPrescriptionPlanner planner;
    private final PrescriptionValidator validator;
    private final SessionDurationCalculator duration;
    private final MuscleVolumeCalculator volume;

    @Transactional(readOnly = true)
    public Result generate(Context context) {
        var rule = registry.require(context.protocolId());
        var readiness = optPolicy.preparationIssues(rule, context.readiness());
        if (!readiness.isEmpty()) return failure("INELIGIBLE_PROFILE", readiness);
        var catalogue = eligibility.eligible(context, rule);
        if (hybrid != null) context = hybrid.planningContext(context, catalogue.values());
        var draft = planner.plan(context, rule, catalogue);
        if (draft.plan() == null) return failure("INSUFFICIENT_ELIGIBILITY", draft.issues());
        var issues = validator.validateGenerated(context, draft.plan(), rule, catalogue);
        if (!issues.isEmpty()) return failure("VALIDATION_REJECTED", issues);
        return result(context, draft.plan(), catalogue, draft.selection());
    }

    @Transactional(readOnly = true)
    public Result validateManual(Context context, Plan plan) {
        var rule = registry.require(context.protocolId());
        var readiness = optPolicy.preparationIssues(rule, context.readiness());
        if (!readiness.isEmpty()) return failure("INELIGIBLE_PROFILE", readiness);
        var catalogue = eligibility.eligible(context, rule);
        var issues = validator.validate(context, plan, rule, catalogue);
        if (!issues.isEmpty()) return failure("VALIDATION_REJECTED", issues);
        return result(context, plan, catalogue, List.of());
    }

    @Transactional(readOnly = true)
    public Map<Long, Candidate> currentCandidates(Context context) {
        var rule = registry.require(context.protocolId());
        return optPolicy.preparationIssues(rule, context.readiness()).isEmpty()
                ? eligibility.eligible(context, rule) : Map.of();
    }

    private Result result(Context context, Plan plan, Map<Long, Candidate> catalogue, List<Selection> selection) {
        if (hybrid != null && plan.sessions().stream().flatMap(session -> session.blocks().stream())
                .filter(block -> block.purpose() == Purpose.WORK).flatMap(block -> block.items().stream())
                .map(item -> catalogue.get(item.dose().exerciseId())).filter(Objects::nonNull)
                .noneMatch(candidate -> candidate.metadata().goals().contains(context.readiness().goal())))
            return failure("INSUFFICIENT_ELIGIBILITY", List.of("INSUFFICIENT_ELIGIBLE_EXERCISES_FOR_GOAL"));
        var seconds = new EnumMap<DayOfWeek, Integer>(DayOfWeek.class);
        var breakdown = new EnumMap<DayOfWeek, Duration>(DayOfWeek.class);
        plan.sessions().forEach(session -> {
            var estimate = duration.calculate(session, catalogue);
            var ramps = SessionDurationCalculator.approach(context,session,catalogue,estimate.totalSeconds());
            int extra = ramps.stream().mapToInt(SessionDurationCalculator.Ramp::seconds).sum();
            estimate = new Duration(estimate.workSeconds(),estimate.restSeconds(),estimate.transitionSeconds(),
                    estimate.warmUpSeconds()+extra,estimate.coolDownSeconds(),ramps.stream().map(SessionDurationCalculator.Ramp::name).toList(),
                    duration.complementarySeconds(session,catalogue));
            seconds.put(session.day(), estimate.totalSeconds());
            breakdown.put(session.day(), estimate);
        });
        return new Result("VALIDATED_PREVIEW", plan, Collections.unmodifiableMap(seconds), Collections.unmodifiableMap(breakdown),
                volume.calculate(plan.sessions(), catalogue), selection, List.of());
    }

    private Result failure(String status, List<String> issues) {
        return new Result(status, null, Map.of(), Map.of(), Map.of(), List.of(), issues);
    }
}
