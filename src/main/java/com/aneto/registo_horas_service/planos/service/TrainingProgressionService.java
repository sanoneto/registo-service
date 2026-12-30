package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Completion;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.SetRecord;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Source;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Symptom;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Technique;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TrainingProgressionService {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private HybridTrainingPolicy hybrid;
    public record Recommendation(ProgressionPolicy.Decision decision, List<Long> verifiedRegressions) {}
    public record Preview(RecoveryPolicy.Assessment recovery, PhaseTransitionService.Decision transition,
                          Result prescription, List<Recommendation> recommendations, boolean repetitionsAdjusted) {}

    public record Evaluation(Context context, Preview preview) {}

    private final TrainingHistoryService history;
    private final RecoveryPolicy recovery;
    private final ProgressionPolicy progression;
    String criteria(){return progression.criteria();}
    private final PhaseTransitionService transitions;
    private final ProtocolRegistry registry;
    private final PrescriptionOrchestrator prescriptions;
    private final ExerciseEligibilityFilter eligibility;
    private final ExerciseCatalogMetadataRepository catalogue;

    @Transactional(readOnly = true)
    public Preview preview(UUID planId, Context request, Authentication actor) {
        return evaluate(planId, request, actor).preview();
    }

    @Transactional(readOnly = true)
    public Evaluation evaluate(UUID planId, Context request, Authentication actor) {
        Instant now = Instant.now();
        var sessions = history.recent(planId, actor, now);
        return evaluateAuthorizedHistory(planId, request, now, sessions);
    }

    Context screeningContext(Context request, Instant now, List<TrainingHistory.Session> sessions) {
        return incorporateHistory(request, sessions.stream()
                .filter(s -> s.performedAt().isAfter(now.minus(java.time.Duration.ofDays(28)))).toList(),
                recovery.assess(now, sessions));
    }

    Evaluation evaluateAuthorizedHistory(UUID planId, Context request, Instant now, List<TrainingHistory.Session> sessions) {
        return evaluateAuthorizedHistory(planId, request, now, sessions, false);
    }

    Evaluation evaluateAuthorizedHistory(UUID planId, Context request, Instant now, List<TrainingHistory.Session> sessions,
                                         boolean maintenance) {
        return evaluateAuthorizedHistory(planId, request, now, sessions, maintenance, null);
    }

    Evaluation evaluateAuthorizedHistory(UUID planId, Context request, Instant now, List<TrainingHistory.Session> sessions,
                                         boolean maintenance, RecoveryPolicy.Assessment external) {
        if (external != null && (!sessions.isEmpty() || !request.readiness().assessedEntry()
                || !FitnessScope.active() || maintenance || planId!=null))
            throw FitnessRoutes.denied("EXTERNAL_SCOPE_INVALID");
        var recoveryDecision = external == null ? recovery.assess(now, sessions) : external;
        var rule = registry.require(request.protocolId());
        var recentForEvidence = sessions.stream()
                .filter(session -> session.performedAt().isAfter(now.minus(java.time.Duration.ofDays(28)))).toList();
        var context = incorporateHistory(request, recentForEvidence, recoveryDecision);
        var current = sessions.stream().filter(session -> planId == null || session.planId().equals(planId))
                .map(session -> session.details().protocolId()).filter(Objects::nonNull).findFirst().orElse(null);
        if (current != null) {
            try {
                registry.require(current);
            } catch (IllegalArgumentException ex) {
                current = null;
            }
        }
        var transition = transitions.assess(current, rule.id(), context.readiness());
        var generated = prescriptions.generate(context);
        if (FitnessScope.policy(hybrid) != null && generated.plan() != null && generated.issues().isEmpty()) {
            var next = FitnessScope.policy(hybrid).modulate(context, rule, recoveryDecision.state(), generated.plan());
            if (!next.equals(generated.plan())) {
                var checked = prescriptions.validateManual(context, next);
                if (checked.plan() == null)
                    return new Evaluation(context, new Preview(recoveryDecision, transition, checked, List.of(), false));
                generated = new Result(checked.status(), checked.plan(), checked.sessionSeconds(), checked.sessionDuration(),
                        checked.muscleVolume(), generated.selection(), checked.issues());
            }
        }
        var recommendations = new LinkedHashMap<Long, Recommendation>();
        var candidates = eligibility.eligible(context, rule);


        var latest = latestExerciseRecords(recentForEvidence);
        latest.forEach((id, previous) -> {
            if (previous.observation().technique() != Technique.DEGRADED
                    && !Boolean.FALSE.equals(previous.observation().tolerated())) return;
            var old = catalogue.findById(id).filter(row -> row.getState() == State.VERIFIED
                    && row.getRevision() == previous.observation().exerciseRevision());
            var alternatives = old.stream().flatMap(row -> row.getRelations().stream())
                    .filter(link -> link.kind() == RelationKind.REGRESSION && candidates.containsKey(link.targetExerciseId()))
                    .map(link -> link.targetExerciseId()).sorted().toList();
            var decision = progression.regression(id);
            recommendations.put(id, new Recommendation(decision, alternatives));
        });
        if (generated.plan() == null) {
            return new Evaluation(context, new Preview(recoveryDecision, transition, generated, List.copyOf(recommendations.values()), false));
        }
        for (var session : generated.plan().sessions()) {
            for (var block : session.blocks()) {
                if (block.purpose() != Purpose.WORK) continue;
                for (var item : block.items()) {
                    var dose = item.dose();
                    var allowed = rule.sequence().stream().filter(entry -> entry.role() == dose.role()).findFirst().orElseThrow();
                    recommendations.computeIfAbsent(dose.exerciseId(), id -> new Recommendation(
                            progression.assess(rule, allowed, dose, recentForEvidence, recoveryDecision), List.of()));
                }
            }
        }

        // Only one independently validated change is applied. Load and volume proposals require review.
        var increase = recommendations.values().stream().map(Recommendation::decision)
                .filter(decision -> decision.action() == ProgressionPolicy.Action.INCREASE_REPS).findFirst();
        if (!maintenance && increase.isPresent() && (FitnessScope.policy(hybrid) == null || FitnessScope.policy(hybrid).permitsIncrease(context, rule,
                recoveryDecision.state(), generated.plan(), transition, increase.get().exerciseId()))) {
            var revised = addRepetitions(generated.plan(), increase.get());
            var validation = prescriptions.validateManual(context, revised);
            if (validation.plan() != null) {
                var reviewed = new Result(validation.status(), validation.plan(), validation.sessionSeconds(),
                        validation.sessionDuration(), validation.muscleVolume(), generated.selection(), validation.issues());
                return new Evaluation(context, new Preview(recoveryDecision, transition, reviewed, List.copyOf(recommendations.values()), true));
            }
        }
        return new Evaluation(context, new Preview(recoveryDecision, transition, generated, List.copyOf(recommendations.values()), false));
    }

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    TechnicalCatalogue technical;
    private Context incorporateHistory(Context request, List<TrainingHistory.Session> sessions, RecoveryPolicy.Assessment assessment) {
        var highEffort = new java.util.HashSet<Long>();
        var tolerance = new TreeMap<Long, Boolean>();
        var latest = latestExerciseRecords(sessions);
        catalogue.findAllById(latest.keySet()).forEach(row -> {
            var observed = latest.get(row.getExerciseId()).observation();
            boolean same=row.getRevision()==observed.exerciseRevision()
                    || (FitnessScope.policy(hybrid) == null && technical!=null && technical.current(row,observed.exerciseRevision())!=null);
            if (same) {
                // Inspect every set of the latest exposure, including effort at the end of the session.
                sessions.stream().map(session -> session.details().sets().stream().map(SetRecord::observation)
                        .filter(set -> set.exerciseId().longValue() == row.getExerciseId()).toList())
                        .filter(sets -> !sets.isEmpty()).findFirst()
                        .filter(sets -> sets.stream().anyMatch(set -> set.exerciseRevision().longValue() == observed.exerciseRevision()
                                && ((set.rpe() != null && set.rpe() >= 8) || (set.rir() != null && set.rir() <= 2))))
                        .ifPresent(sets -> highEffort.add(row.getExerciseId()));
            }
            if ((same || TechnicalCatalogue.inferred(observed.exerciseRevision())) && observed.technique() == Technique.DEGRADED) {
                tolerance.put(row.getExerciseId(), false);
            } else if ((same || Boolean.FALSE.equals(observed.tolerated())) && observed.tolerated() != null) {
                tolerance.put(row.getExerciseId(), observed.tolerated());
            }
        });
        var observations = new ArrayList<>(sessions.stream()
                .filter(session -> session.details().observationSource() == Source.PROFESSIONAL_OBSERVED)
                .limit(12).map(session -> {
                    var sets = session.details().sets();
                    boolean complete = session.details().completion() == Completion.COMPLETE;
                    var check = session.details().checkIn();
                    boolean recovered = check != null && check.fatigue() != null && check.fatigue() <= 3
                            && check.sleepQuality() != null && check.sleepQuality() >= 3
                            && !Boolean.TRUE.equals(check.functionalLimitation());
                    return new OptPhasePolicy.Observation(complete
                            && sets.stream().allMatch(row -> row.observation().technique() == Technique.CONTROLLED),
                            complete && sets.stream().allMatch(row -> Boolean.TRUE.equals(row.observation().tolerated())
                                    && row.observation().symptom() == Symptom.NONE), recovered);
                }).toList());
        // History is queried newest-first. The phase policy evaluates the last two observations.
        Collections.reverse(observations);
        var reported = request.readiness();
        var screening = assessment.state() == RecoveryPolicy.State.SUSPEND && reported.screening() == OptPhasePolicy.Screening.CLEARED
                ? OptPhasePolicy.Screening.REVIEW_REQUIRED : reported.screening();
        var readiness = new OptPhasePolicy.Readiness(screening, reported.goal(), reported.observedPreparation(),
                reported.capacity(), observations, reported.assessedEntry() && sessions.isEmpty());
        var recoveryLevel = assessment.state() == RecoveryPolicy.State.REDUCED || assessment.state() == RecoveryPolicy.State.DELOAD
                || request.recovery() == Recovery.REDUCED ? Recovery.REDUCED : Recovery.NORMAL;
        return new Context(request.protocolId(), readiness, request.experience(), recoveryLevel, request.equipment(),
                request.declaredConditions(), request.availability(), request.requiredPatterns(), request.preferredIds(),
                tolerance, request.observedPowerVariants(), request.preferredFrequency(), highEffort, request.weeklyGroups(), request.mainBlockDuration());
    }

    private static Map<Long, SetRecord> latestExerciseRecords(List<TrainingHistory.Session> sessions) {
        var result = new LinkedHashMap<Long, SetRecord>();
        var risk = new HashMap<Long, UUID>();
        for (var session : sessions) {
            for (var record : session.details().sets()) {
                var entry = record.observation();
                var id = entry.exerciseId();
                risk.putIfAbsent(id, session.sessionKey());
                if (risk.get(id).equals(session.sessionKey())) {
                    if (entry.technique() == Technique.DEGRADED || Boolean.FALSE.equals(entry.tolerated())) result.put(id, record);
                    else result.putIfAbsent(id, record);
                }
            }
        }
        return result;
    }

    private static Plan addRepetitions(Plan original, ProgressionPolicy.Decision decision) {
        var sessions = original.sessions().stream().map(session -> new Session(session.day(),
                session.blocks().stream().map(block -> new Block(block.purpose(),
                        block.items().stream().map(item -> {
                            var dose = item.dose();
                            if (dose.exerciseId() != decision.exerciseId()) return item;
                            return new Item(new OptPhasePolicy.ExerciseDose(dose.exerciseId(), dose.catalogRevision(),
                                    dose.role(), dose.sets(), decision.nextReps(), dose.tempo(), dose.percent1rm(),
                                    dose.lowLoadHighVelocityObserved()), item.holdSeconds());
                        }).toList(), block.restBetweenExercisesSeconds(), block.restAfterRoundSeconds())).toList())).toList();
        return new Plan(original.protocolVersion(), original.policyVersion(), sessions);
    }
}
