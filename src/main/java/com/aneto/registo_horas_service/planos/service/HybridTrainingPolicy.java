package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.HybridReview;
import java.time.DayOfWeek;
import java.util.*;

@Component
@Profile("(dev | test) & !prod & !production")
@ConditionalOnExpression("${training.prescription.hybrid-dev:false} && !${training.prescription.commercial:false} && !${training.prescription.v1-only:false}")
final class HybridTrainingPolicy {
    static final String VERSION = "proact-hybrid-2.0";
    enum Cycle { RECOVERY, LINEAR, UNDULATING, BLOCK }

    Cycle cycle(Context ctx, ProtocolRegistry.Rule rule, RecoveryPolicy.State state, int days) {
        if (ctx.recovery() == Recovery.REDUCED || state == RecoveryPolicy.State.REDUCED
                || state == RecoveryPolicy.State.DELOAD || state == RecoveryPolicy.State.SUSPEND)
            return Cycle.RECOVERY;
        if (rule.phase() == OptPhase.POWER || rule.phase() == OptPhase.MAXIMAL_STRENGTH)
            return Cycle.BLOCK;
        if (days >= 2 && state == RecoveryPolicy.State.READY && ctx.experience() != Level.LOW
                && rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT && ctx.highEffortIds().isEmpty())
            return Cycle.UNDULATING;
        return Cycle.LINEAR;
    }

    Context planningContext(Context ctx, Collection<ExerciseEligibilityFilter.Candidate> catalogue) {
        if (!TrainingQuality.v1Profile(ctx)) return ctx;
        var available = EnumSet.noneOf(Pattern.class);
        catalogue.forEach(candidate -> available.addAll(candidate.metadata().patterns()));
        if (!available.containsAll(TrainingQuality.coveragePatterns())) return ctx;
        var required = new HashSet<>(ctx.requiredPatterns());
        required.addAll(TrainingQuality.coveragePatterns());
        return new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),ctx.equipment(),
                ctx.declaredConditions(),ctx.availability(),Set.copyOf(required),ctx.preferredIds(),
                ctx.latestTolerated(),ctx.observedPowerVariants(),ctx.preferredFrequency(),ctx.highEffortIds());
    }

    boolean permitsIncrease(Context ctx, ProtocolRegistry.Rule rule, RecoveryPolicy.State state, Plan plan,
                            PhaseTransitionService.Decision transition, long id) {
        if (state != RecoveryPolicy.State.READY || ctx.recovery() != Recovery.NORMAL
                || ctx.highEffortIds().contains(id) || transition.action() != PhaseTransitionService.Action.MAINTAIN)
            return false;
        // A single increment cannot be propagated across different doses or into a timed hold.
        var exposures = plan.sessions().stream().flatMap(session -> session.blocks().stream())
                .flatMap(block -> block.items().stream()).filter(item -> item.dose().exerciseId() == id).toList();
        return cycle(ctx, rule, state, plan.sessions().size()) != Cycle.BLOCK
                && exposures.stream().allMatch(item -> item.holdSeconds() == 0)
                && exposures.stream().distinct().count() == 1;
    }

    // Only down-modulate intensity. Never change pair order, effort ceilings or movement identity.
    Plan modulate(Context ctx, ProtocolRegistry.Rule rule, RecoveryPolicy.State state, Plan base) {
        var mode = cycle(ctx, rule, state, base.sessions().size());
        if (mode != Cycle.UNDULATING && mode != Cycle.RECOVERY) return base;
        var sessions = new ArrayList<Session>();
        for (var session : base.sessions()) {
            if (mode == Cycle.UNDULATING && sessions.size() % 2 == 0) {
                sessions.add(session);
                continue;
            }
            var blocks = session.blocks().stream().map(block -> {
                if (block.purpose() != Purpose.WORK) return block;
                var items = block.items().stream().map(item -> {
                    var d = item.dose();
                    var limit = rule.sequence().stream().filter(x -> x.role() == d.role()).findFirst().orElseThrow();
                    if (d.percent1rm() == null || limit.percent1rm() == null) return item;
                    int reps = item.holdSeconds() > 0 ? d.reps() : Math.max(limit.reps().min(), d.reps()-1);
                    return new Item(new ExerciseDose(d.exerciseId(), d.catalogRevision(), d.role(), d.sets(),
                            reps, d.tempo(), limit.percent1rm().min(), d.lowLoadHighVelocityObserved()), item.holdSeconds());
                }).toList();
                return new Block(block.purpose(), items, block.restBetweenExercisesSeconds(), block.restAfterRoundSeconds());
            }).toList();
            sessions.add(new Session(session.day(), blocks, session.preparation()));
        }
        return new Plan(base.protocolVersion(), base.policyVersion(), List.copyOf(sessions));
    }

    HybridReview review(TrainingProgressionService.Evaluation evaluation, ProtocolRegistry.Rule rule, Result result,
                  boolean fatLoss, boolean maintenance, boolean edited) {
        var ctx = evaluation.context();
        var preview = evaluation.preview();
        var sessions = result.plan().sessions();
        var mode = cycle(ctx, rule, preview.recovery().state(), sessions.size());
        var alerts = new ArrayList<String>();
        if (preview.recovery().state() == RecoveryPolicy.State.UNKNOWN)
            alerts.add("Recuperação sem histórico suficiente. Confirmar tolerância antes de progredir.");
        if (sessions.size() < 2) alerts.add("Menos de dois dias de força. Rever disponibilidade e cobertura muscular.");
        if (edited) alerts.add("Dose editada. Rever a distribuição de esforço antes da aprovação.");
        var cycle = switch (mode) {
            case RECOVERY -> "Recuperação prioritária. Rever a fadiga e a necessidade de descarga.";
            case LINEAR -> "Progressão linear condicionada pela técnica e tolerância observadas.";
            case UNDULATING -> "Estratégia ondulatória. Alternar estímulos dentro dos limites da fase, sem forçar aumentos.";
            case BLOCK -> "Bloco de " + rule.label() + ". Reavaliar antes da transição e parar se a qualidade do gesto diminuir.";
        };
        if (maintenance && mode != Cycle.RECOVERY) cycle = "Manutenção da condição física. Confirmar a tolerância à dose atual.";
        String progress = mode == Cycle.RECOVERY || maintenance || edited ? "Não aumentar a dose antes de reavaliar."
                : preview.repetitionsAdjusted() ? "Repetições ajustadas após validação. Confirmar a reserva antes de rever a carga."
                : "Registar RPE ou RIR quando aplicável. Progredir nas repetições antes de rever a carga.";
        if (preview.transition() != null && preview.transition().action() == PhaseTransitionService.Action.PROGRESS)
            alerts.add("Mudança de fase proposta. Confirmar preparação técnica e tolerância antes de aprovar o bloco.");
        if (!edited) for (var recommendation : preview.recommendations()) {
            var decision = recommendation.decision();
            var action = switch (decision.action()) {
                case TECHNIQUE_REVIEW, REGRESSION_REVIEW -> "Rever a técnica e considerar uma regressão verificada.";
                case LOAD_REVIEW -> maintenance || mode == Cycle.RECOVERY ? null : "Limite de repetições repetido. Rever a carga sem a aumentar automaticamente.";
                case VOLUME_REVIEW -> maintenance || mode == Cycle.RECOVERY ? null : "Rever o volume após exposições comparáveis.";
                case SUSPEND -> "Suspender e solicitar avaliação profissional.";
                default -> null;
            };
            if (action != null) alerts.add("Exercício " + decision.exerciseId() + " · " + action);
        }
        var goal = ctx.readiness().goal();
        String aerobic = "Atividade aeróbia semanal por avaliar separadamente.";
        if (fatLoss || goal == Goal.ENDURANCE || goal == Goal.GENERAL_FITNESS) {
            var occupied = EnumSet.noneOf(DayOfWeek.class);
            sessions.forEach(day -> occupied.add(day.day()));
            var slot = ctx.availability().stream().filter(a -> !occupied.contains(a.day()))
                    .sorted(Comparator.comparingInt(Availability::minutes).reversed().thenComparing(Availability::day))
                    .findFirst();
            aerobic = mode == Cycle.RECOVERY || mode == Cycle.BLOCK ? "Preservar a recuperação antes de combinar estímulos."
                    : slot.map(a -> "Avaliar trabalho aeróbio moderado em dia separado, "
                    + a.day().getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("pt-PT"))
                    + " (" + a.minutes() + " min disponíveis, sem dose prescrita).")
                    .orElse("Sem dia livre para resistência aeróbia. Rever o calendário antes de a incluir.");
        }
        return new HybridReview(VERSION, cycle, progress, aerobic, List.copyOf(alerts));
    }
}
