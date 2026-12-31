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
    // DEV coverage snapshot. This is only intersected with currently authorised candidates.
    static final Set<Long> COVERAGE_V23 = Set.of(
            37L,38L,41L,42L,44L,47L,48L,49L,50L,
            52L,55L,57L,62L,65L,71L,76L,79L,86L,
            90L,92L,97L,104L,150L,196L,215L,272L,
            243L,136L,177L,143L,142L);
    private Set<Long> previousIds = COVERAGE_V23;

    @org.springframework.beans.factory.annotation.Value("${training.prescription.previous-catalog-ids:}")
    void previousCatalogue(String ids) {
        previousIds = ids.isBlank() ? COVERAGE_V23 : Arrays.stream(ids.split(",")).map(String::trim)
                .map(Long::valueOf).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private final ProtocolRegistry registry;
    private final OptPhasePolicy optPolicy;
    private final ExerciseEligibilityFilter eligibility;
    private final WeeklyPrescriptionPlanner planner;
    private final PrescriptionValidator validator;
    private final SessionDurationCalculator duration;
    private final MuscleVolumeCalculator volume;

    @Transactional(readOnly = true)
    public Result generate(Context context) {
        return generate(context,null);
    }

    @Transactional(readOnly = true)
    public Result generate(Context context, Plan incumbent) {
        var rule = registry.require(context.protocolId());
        var readiness = optPolicy.preparationIssues(rule, context.readiness());
        if (!readiness.isEmpty()) return failure("INELIGIBLE_PROFILE", readiness);
        var catalogue = strengthPool(eligibility.eligible(context, rule));
        if (FitnessScope.policy(hybrid) != null) context = FitnessScope.policy(hybrid).planningContext(context, catalogue.values());
        if (FitnessScope.policy(hybrid) != null && incumbent == null && !previousIds.isEmpty()) {
            var previous = new LinkedHashMap<>(catalogue);
            previous.keySet().retainAll(previousIds);
            if (!previous.isEmpty() && previous.size() < catalogue.size()) {
                var prior = planner.hybridPlan(context,rule,previous,null);
                if (prior.issues().isEmpty()) incumbent = prior.plan();
            }
        }
        var draft = FitnessScope.policy(hybrid) == null ? planner.plan(context,rule,catalogue)
                : planner.hybridPlan(context,rule,catalogue,incumbent);
        if (draft.plan() == null) return failure("INSUFFICIENT_ELIGIBILITY", draft.issues());
        var issues = validator.validateGenerated(context, draft.plan(), rule, catalogue);
        if (!issues.isEmpty()) return failure("VALIDATION_REJECTED", issues);
        if(context.mainBlockDuration())draft=FitnessScope.policy(hybrid)==null
                ? planner.distributeMain(context,rule,catalogue,draft)
                : planner.fitMain(context,rule,catalogue,draft);
        var result = result(context, draft.plan(), catalogue, draft.selection());
        if (FitnessScope.policy(hybrid) != null && !draft.issues().isEmpty() && result.plan() != null)
            return new Result("INCOMPLETE_COVERAGE",result.plan(),result.sessionSeconds(),result.sessionDuration(),
                    result.muscleVolume(),result.selection(),draft.issues());
        return result;
    }

    @Transactional(readOnly = true)
    public Result validateManual(Context context, Plan plan) {
        var rule = registry.require(context.protocolId());
        var readiness = optPolicy.preparationIssues(rule, context.readiness());
        if (!readiness.isEmpty()) return failure("INELIGIBLE_PROFILE", readiness);
        var catalogue = strengthPool(eligibility.eligible(context, rule));
        var issues = validator.validate(context, plan, rule, catalogue);
        if (!issues.isEmpty()) return failure("VALIDATION_REJECTED", issues);
        return result(context, plan, catalogue, List.of());
    }

    @Transactional(readOnly = true)
    java.util.OptionalInt weeklyCeiling(Context context) {
        return planner.weeklyCeiling(context,registry.require(context.protocolId()),currentCandidates(context));
    }

    String complementReview(Context context, Plan plan) {
        if(!context.mainBlockDuration() || !TrainingQuality.v1Profile(context) || FitnessScope.active()
                || FitnessScope.policy(hybrid)!=null || context.recovery()!=Recovery.NORMAL
                || !context.declaredConditions().isEmpty() || !context.highEffortIds().isEmpty()) return "";
        var pool=currentCandidates(context);
        var option=planner.complement(context,registry.require(context.protocolId()),pool,plan);
        if(option.isEmpty())return " Sem complemento de força elegível para acrescentar diretamente. Rever a duração por dia.";
        var proposal=option.get();
        if(validateManual(context,proposal.preview()).plan()==null)return "";
        var dose=proposal.block().items().getFirst().dose();
        return " Proposta para revisão profissional, fora do plano e dos tempos apresentados. Dia "+proposal.day()+
                " · "+proposal.exercise().name()+" · "+dose.sets()+" × "+dose.reps()+
                (proposal.exercise().metadata().laterality()==com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Laterality.BILATERAL?"":" por lado")+
                " · "+dose.percent1rm()+"% de 1RM · cadência 2-0-2 · pausa "+proposal.block().restAfterRoundSeconds()+
                " s · acréscimo estimado "+proposal.seconds()/60+" min "+proposal.seconds()%60+" s. Revalidar a semana antes de aprovar.";
    }

    @Transactional(readOnly = true)
    public Map<Long, Candidate> currentCandidates(Context context) {
        var rule = registry.require(context.protocolId());
        return optPolicy.preparationIssues(rule, context.readiness()).isEmpty()
                ? eligibility.eligible(context, rule) : Map.of();
    }

    private Map<Long,Candidate> strengthPool(Map<Long,Candidate> eligible) {
        if (FitnessScope.policy(hybrid) == null) return eligible;
        var pool = new java.util.LinkedHashMap<>(eligible);
        pool.values().removeIf(HybridTrainingPolicy::cardio);
        return pool;
    }

    private Result result(Context context, Plan plan, Map<Long, Candidate> catalogue, List<Selection> selection) {
        if (FitnessScope.policy(hybrid) != null && plan.sessions().stream().flatMap(session -> session.blocks().stream())
                .filter(block -> block.purpose() == Purpose.WORK).flatMap(block -> block.items().stream())
                .map(item -> catalogue.get(item.dose().exerciseId())).filter(Objects::nonNull)
                .noneMatch(candidate -> candidate.metadata().goals().contains(context.readiness().goal())))
            return failure("INSUFFICIENT_ELIGIBILITY", List.of("INSUFFICIENT_ELIGIBLE_EXERCISES_FOR_GOAL"));
        var seconds = new EnumMap<DayOfWeek, Integer>(DayOfWeek.class);
        var breakdown = new EnumMap<DayOfWeek, Duration>(DayOfWeek.class);
        plan.sessions().forEach(session -> {
            var timed = context.mainBlockDuration() ? new Session(session.day(),session.blocks(),
                    SessionDurationCalculator.guidedPreparation(context,session)) : session;
            var estimate = duration.calculate(timed, catalogue);
            var ramps = SessionDurationCalculator.approach(context,session,catalogue,estimate.totalSeconds());
            int extra = ramps.stream().mapToInt(SessionDurationCalculator.Ramp::seconds).sum();
            int complement = duration.complementarySeconds(session,catalogue);
            // A timed, unloaded postural exercise when a core dose would breach weekly limits.
            int posture = context.mainBlockDuration() && complement==0 ? 60 : 0;
            if(context.mainBlockDuration() && complement>0) {
                var work = session.blocks().stream().filter(b->b.purpose()==Purpose.WORK).toList();
                if(!work.isEmpty()) complement += work.getLast().restAfterRoundSeconds();
            }
            estimate = new Duration(estimate.workSeconds()+posture,estimate.restSeconds(),estimate.transitionSeconds(),
                    estimate.warmUpSeconds()+extra,estimate.coolDownSeconds(),ramps.stream().map(SessionDurationCalculator.Ramp::name).toList(),
                    complement+posture);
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
