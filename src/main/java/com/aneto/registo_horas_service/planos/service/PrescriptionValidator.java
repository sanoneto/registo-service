package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Contraction;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Pattern;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.service.PrescriptionPolicy.Limits;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Role;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Rule;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PrescriptionValidator {
    private final OptPhasePolicy optPolicy;
    private final PrescriptionPolicy policy;
    private final SessionDurationCalculator duration;
    private final MuscleVolumeCalculator volume;

    List<String> validateGenerated(Context context, Plan plan, Rule rule, Map<Long,Candidate> catalogue) {
        var issues=validate(context,plan,rule,catalogue);
        if(!issues.isEmpty())return issues;
        var layout=new WeekComposition(context,rule,catalogue,this,duration,95);
        for(var day:plan.sessions()){
            if(!layout.ordered(day))return List.of("SESSION_SEQUENCE_INVALID");
        }
        return List.of();
    }

    List<String> validate(Context context, Plan plan, Rule rule, Map<Long, Candidate> catalogue) {
        var issues = new LinkedHashSet<>(optPolicy.preparationIssues(rule, context.readiness()));
        if (!rule.version().equals(plan.protocolVersion()) || !policy.acceptsVersion(plan.policyVersion(), plan.sessions().size())) {
            issues.add("POLICY_VERSION_MISMATCH");
        }
        var available = availability(context);
        if (context.requestedDays() > available.size() || plan.sessions().size() > context.requestedDays())
            issues.add("REQUESTED_FREQUENCY_MISMATCH");
        var limits = policy.limits(context, rule);
        if (plan.sessions().size() > limits.systemicDays()) issues.add("WEEKLY_RECOVERY_LIMIT");
        var usedDays = EnumSet.noneOf(DayOfWeek.class);
        var patterns = EnumSet.noneOf(Pattern.class);

        for (var session : plan.sessions()) {
            if (!usedDays.add(session.day()) || !available.containsKey(session.day())) issues.add("SESSION_DAY_UNAVAILABLE");
            boolean coreSeen = false;
            var workIds = new HashSet<Long>();
            for (var block : session.blocks()) {
                for (var item : block.items()) {
                    var dose = item.dose();
                    if (dose.sets() < 1 || dose.sets() > 6 || dose.reps() < 1 || dose.reps() > 20) {
                        issues.add("SETS_OR_REPS_OUTSIDE_LIMITS");
                        continue;
                    }
                    var candidate = catalogue.get(dose.exerciseId());
                    if (candidate == null || candidate.revision() != dose.catalogRevision()) {
                        issues.add("EXERCISE_NOT_ELIGIBLE_OR_REVISION_CHANGED:" + dose.exerciseId());
                        continue;
                    }
                    if (!ExerciseEligibilityFilter.roleAllowed(dose.exerciseId(), rule.phase(), dose.role()))
                        issues.add("STRENGTH_ONLY_VARIANT");
                    boolean isometric = isIsometric(candidate);
                    if (isometric != (item.holdSeconds() > 0) || (isometric && item.holdSeconds() < 5)) {
                        issues.add("INVALID_ISOMETRIC_DURATION:" + dose.exerciseId());
                    }
                    if (block.purpose() == Purpose.CORE) {
                        if (coreSeen || (TrainingQuality.legacyControl(candidate.id(),candidate.metadata()) ? candidate.revision()!=1 : !ExerciseEligibilityFilter.allowed(candidate.id(),candidate.metadata(),rule.phase(),context.experience())) || !TrainingQuality.core(candidate.id(), candidate.metadata())
                                || !block.equals(TrainingQuality.accessory(candidate, context, rule))) issues.add("INVALID_CORE_DOSE");
                        coreSeen = true;
                    } else if (TrainingQuality.core(candidate.id(), candidate.metadata()) || !ExerciseEligibilityFilter.allowed(candidate.id(), candidate.metadata(), rule.phase(), context.experience())) {
                        issues.add("INVALID_PHASE_OR_CORE_ROLE");
                    } else if (block.purpose() == Purpose.WORK) {
                        if (coreSeen) issues.add("CORE_BEFORE_PRIMARY_WORK");
                        if (!workIds.add(dose.exerciseId())) issues.add("DUPLICATE_WORK_EXERCISE_IN_SESSION");
                        patterns.addAll(candidate.metadata().patterns());
                        if (dose.percent1rm() != null && dose.percent1rm() > limits.maxPercent1rm()) issues.add("INTENSITY_ABOVE_POLICY");
                        if (dose.role() == Role.POWER && (isometric || !context.observedPowerVariants().contains(dose.exerciseId()))) {
                            issues.add("POWER_VARIANT_NOT_OBSERVED");
                        }
                    } else if (block.items().size() != 1 || dose.role() != Role.CONTROL || dose.sets() > 3
                            || dose.reps() > 20 || dose.lowLoadHighVelocityObserved()
                            || dose.tempo() == ProtocolRegistry.Tempo.EXPLOSIVE_INTENT
                            || (dose.percent1rm() != null && dose.percent1rm() > 50)) {
                        issues.add("ANCILLARY_BLOCK_OUTSIDE_LIMITS");
                    }
                }
            }
        }
        if (!issues.isEmpty()) return List.copyOf(issues);

        for (var session : plan.sessions()) {
            int budgeted = context.mainBlockDuration() ? duration.mainSeconds(session, catalogue)
                    : duration.calculate(session, catalogue).totalSeconds();
            if (budgeted > available.get(session.day()) * 60) {
                issues.add("SESSION_DURATION_EXCEEDED:" + session.day());
            }
        }
        issues.addAll(volumeIssues(plan.sessions(), catalogue, limits));
        issues.addAll(WeeklyFocus.issues(context, plan, catalogue));
        if (!patterns.containsAll(context.requiredPatterns())) issues.add("REQUIRED_MOVEMENT_PATTERNS_NOT_COVERED");

        var optSessions = plan.sessions().stream().map(session -> new OptPhasePolicy.Session(session.blocks().stream()
                .filter(block -> block.purpose() == Purpose.WORK)
                .map(block -> new OptPhasePolicy.Block(block.items().stream().map(Item::dose).toList(),
                        block.restBetweenExercisesSeconds(), block.restAfterRoundSeconds())).toList())).toList();
        if (optSessions.stream().anyMatch(session -> session.blocks().isEmpty())) issues.add("SESSION_WITHOUT_WORK_BLOCK");
        else issues.addAll(optPolicy.assess(new OptPhasePolicy.Assessment(context.protocolId(), context.readiness(),
                context.equipment(), context.declaredConditions(), optSessions, context.experience()), catalogue).issues());
        return List.copyOf(issues);
    }

    List<String> volumeIssues(List<Session> sessions, Map<Long, Candidate> catalogue, Limits limits) {
        var issues = new ArrayList<String>();
        var muscleDays = new EnumMap<Muscle, Set<DayOfWeek>>(Muscle.class);
        sessions.forEach(session -> session.blocks().stream().filter(block -> block.purpose() == Purpose.WORK || block.purpose() == Purpose.CORE)
                .flatMap(block -> block.items().stream()).forEach(item ->
                        catalogue.get(item.dose().exerciseId()).metadata().primaryMuscles().forEach(muscle ->
                                muscleDays.computeIfAbsent(muscle, ignored -> EnumSet.noneOf(DayOfWeek.class)).add(session.day()))));

        // A loaded press exposes the shoulder and elbow extensors in both directions.
        var pressDays = new TreeSet<DayOfWeek>();
        for (var session : sessions) for (var block : session.blocks()) {
            if (block.purpose() != Purpose.WORK) continue;
            for (var item : block.items()) {
                var dose = item.dose();
                if (dose.percent1rm() == null || dose.percent1rm() < 70 || dose.sets() < 2) continue;
                var patterns = catalogue.get(dose.exerciseId()).metadata().patterns();
                if (TrainingQuality.press(patterns))
                    pressDays.add(session.day());
            }
        }
        if (pressDays.size() > 1 && TrainingQuality.minimumGap(List.copyOf(pressDays)) < limits.minRecoveryDays())
            issues.add("PRESS_RECOVERY_GAP_TOO_SHORT");
        volume.calculate(sessions, catalogue).forEach((muscle, metrics) -> {
            var work = metrics.byPurpose().getOrDefault(Purpose.WORK, new Counts(0, 0));
            var core = metrics.byPurpose().getOrDefault(Purpose.CORE, new Counts(0, 0));
            int direct = work.direct() + core.direct();
            if (direct > limits.directSets() || direct + work.indirect() + core.indirect() > limits.totalSets()) {
                issues.add("MUSCLE_VOLUME_EXCEEDED:" + muscle);
            }
            if (metrics.workDays() > limits.muscleDays()) issues.add("MUSCLE_FREQUENCY_EXCEEDED:" + muscle);
            var days = new ArrayList<>(muscleDays.getOrDefault(muscle, Set.of()));
            for (int i = 0; i < days.size(); i++) {
                for (int j = i + 1; j < days.size(); j++) {
                    int gap = Math.abs(days.get(j).getValue() - days.get(i).getValue());
                    if (Math.min(gap, 7 - gap) < limits.minRecoveryDays()) {
                        issues.add("MUSCLE_RECOVERY_GAP_TOO_SHORT:" + muscle);
                    }
                }
            }
        });
        return issues.stream().distinct().toList();
    }

    static Map<DayOfWeek, Integer> availability(Context context) {
        var result = new EnumMap<DayOfWeek, Integer>(DayOfWeek.class);
        for (var day : context.availability()) {
            if (result.putIfAbsent(day.day(), day.minutes()) != null) {
                throw new IllegalArgumentException("A disponibilidade contém um dia repetido.");
            }
        }
        return result;
    }

    static boolean isIsometric(Candidate candidate) {
        return candidate.metadata().contractions().equals(Set.of(Contraction.ISOMETRIC));
    }
}
