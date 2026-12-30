package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.HybridReview;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.Week;
import java.time.DayOfWeek;
import java.util.*;

@Component
@Profile("(dev | test) & !prod & !production")
@ConditionalOnExpression("${training.prescription.hybrid-dev:false} && !${training.prescription.commercial:false} && !${training.prescription.v1-only:false}")
final class HybridTrainingPolicy {
    static final String VERSION = "proact-hybrid-2.3";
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
                ctx.latestTolerated(),ctx.observedPowerVariants(),ctx.preferredFrequency(),ctx.highEffortIds(),ctx.weeklyGroups(), ctx.mainBlockDuration());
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

    private static Week checkpoint(int number, String instruction, Result dose) {
        var items = dose.plan().sessions().stream().flatMap(session -> session.blocks().stream())
                .filter(block -> block.purpose() == Purpose.WORK).flatMap(block -> block.items().stream()).toList();
        int sets = items.stream().mapToInt(i -> i.dose().sets()).sum();
        int reps = items.stream().filter(i -> i.holdSeconds() == 0).mapToInt(i -> i.dose().sets()*i.dose().reps()).sum();
        return new Week(number, instruction, sets, reps, dose.sessionSeconds().values().stream().mapToInt(Integer::intValue).sum());
    }

    // Only the validated baseline is executable. A lighter week is a review proposal, never a silent edit.
    List<Week> weeks(Cycle mode, TrainingProgressionService.Preview preview, boolean maintenance, boolean edited,
                     Context context, ProtocolRegistry.Rule rule, Result base,
                     java.util.function.Function<Plan,Result> validate) {
        var state = preview.recovery().state();
        boolean hold = maintenance || edited || state != RecoveryPolicy.State.READY || mode == Cycle.RECOVERY;
        String next = hold ? "Manter sem progressão até nova avaliação."
                : switch (mode) {
                    case LINEAR -> "Rever repetições antes da carga com base no RPE e RIR observados.";
                    case UNDULATING -> "Alternar as sessões principais e leves sem transferir aumentos entre doses.";
                    case BLOCK -> "Manter o bloco e confirmar o controlo técnico antes de alterar a intensidade.";
                    case RECOVERY -> "Rever a recuperação.";
                };
        String check = switch (state) {
            case SUSPEND -> "Suspender a execução e solicitar avaliação.";
            case DELOAD -> "Rever a descarga e a tolerância antes de retomar.";
            case UNKNOWN, REDUCED -> "Confirmar recuperação e tolerância antes de repetir a dose.";
            case READY -> "Confirmar a técnica e registar o esforço.";
        };
        if (state == RecoveryPolicy.State.SUSPEND)
            return List.of(new Week(1,check,0,0,0));
        Result lighter = base;
        if (!hold && mode == Cycle.UNDULATING && validate != null) {
            var candidate = modulate(context,rule,RecoveryPolicy.State.REDUCED,base.plan());
            if (!candidate.equals(base.plan())) {
                var checked = validate.apply(candidate);
                if (checked.plan() != null && checked.issues().isEmpty()) lighter = checked;
            }
        }
        String light = lighter == base ? next : "Proposta leve para revisão. Retirar uma repetição por série dinâmica de trabalho até ao mínimo da fase e usar a intensidade mínima da fase.";
        return List.of(checkpoint(1,check,base),checkpoint(2,light,lighter),
                checkpoint(3,next + " Rever o volume acumulado antes de retomar a referência.",base),
                checkpoint(4,light + " Reavaliar a fase sem transição automática.",lighter));
    }

    static int resistanceDaysForFatLoss(int days) {
        return days < 3 ? 0 : days - 1;
    }

    record AerobicPlan(String issue, String description) {}
    static boolean cardio(ExerciseEligibilityFilter.Candidate candidate) {
        var m=candidate.metadata();
        return m.patterns().contains(Pattern.LOCOMOTION) && m.goals().contains(Goal.ENDURANCE)
                && m.equipment().stream().anyMatch(Set.of(Equipment.BIKE,Equipment.ROWER,Equipment.TREADMILL)::contains);
    }

    static AerobicPlan aerobic(Context ctx, Plan plan, Collection<ExerciseEligibilityFilter.Candidate> candidates,
                               RecoveryPolicy.State state) {
        var occupied=EnumSet.noneOf(DayOfWeek.class);
        plan.sessions().forEach(day -> occupied.add(day.day()));
        var free=ctx.availability().stream().filter(a -> !occupied.contains(a.day()))
                .sorted(Comparator.comparingInt(Availability::minutes).reversed().thenComparing(Availability::day)).findFirst();
        if (free.isEmpty()) return new AerobicPlan("CARDIO_NO_SLOT","Sem dia livre para resistência aeróbia. Rever o calendário.");
        var slot=free.get();
        var compatible=candidates.stream().filter(HybridTrainingPolicy::cardio)
                .filter(c -> ctx.equipment().containsAll(c.metadata().equipment()))
                .filter(c -> !ctx.highEffortIds().contains(c.id()) && !Boolean.FALSE.equals(ctx.latestTolerated().get(c.id()))).toList();
        if (compatible.isEmpty()) return new AerobicPlan("CARDIO_CATALOG_UNAVAILABLE",aerobicDose(ctx,slot,List.of()));
        if (state!=RecoveryPolicy.State.READY || ctx.recovery()!=Recovery.NORMAL)
            return new AerobicPlan("CARDIO_RECOVERY_REQUIRED","Reavaliar a recuperação antes de combinar estímulos.");
        String text=aerobicDose(ctx,slot,compatible);
        if (compatible.stream().noneMatch(c -> Boolean.TRUE.equals(ctx.latestTolerated().get(c.id()))))
            return new AerobicPlan("CARDIO_TOLERANCE_REQUIRED",text);
        return new AerobicPlan(null,text+" Volume moderado semanal previsto de "+Math.min(20,slot.minutes()-10)
                +" min. Manter a duração até confirmar nova exposição tolerada. Rever primeiro o tempo, sem aumentar simultaneamente a intensidade.");
    }

    static String aerobicDose(Context ctx, Availability slot, Collection<ExerciseEligibilityFilter.Candidate> catalogue) {
        String day = slot.day().getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("pt-PT"));
        String window = day + " (" + slot.minutes() + " min disponíveis)";
        var activity = catalogue.stream().filter(c -> c.metadata().patterns().contains(Pattern.LOCOMOTION)
                && c.metadata().goals().contains(Goal.ENDURANCE)
                && c.metadata().equipment().stream().anyMatch(Set.of(Equipment.BIKE,Equipment.ROWER,Equipment.TREADMILL)::contains)
                && ctx.equipment().containsAll(c.metadata().equipment())
                && !ctx.highEffortIds().contains(c.id()) && !Boolean.FALSE.equals(ctx.latestTolerated().get(c.id())))
                .min(Comparator.comparing((ExerciseEligibilityFilter.Candidate c) -> !Boolean.TRUE.equals(ctx.latestTolerated().get(c.id())))
                        .thenComparingLong(ExerciseEligibilityFilter.Candidate::id));
        if (activity.isEmpty()) return window + " · Sem modalidade aeróbia verificada e compatível. Não prescrever.";
        var selected = activity.get();
        if (!Boolean.TRUE.equals(ctx.latestTolerated().get(selected.id())))
            return window + " · Confirmar tolerância observada a " + selected.name() + " antes de prescrever.";
        int work = Math.min(20, slot.minutes() - 10);
        return window + " · Proposta para revisão · " + selected.name() + " (#" + selected.id() + ", revisão "
                + selected.revision() + "), uma vez por semana. 5 min leves, " + work
                + " min moderados (esforço 5–6/10, conseguir conversar), 5 min leves. Total " + (work + 10)
                + " min. Reavaliar tolerância antes de aumentar. Interromper perante sintomas.";
    }

    HybridReview review(TrainingProgressionService.Evaluation evaluation, ProtocolRegistry.Rule rule, Result result,
                  boolean fatLoss, boolean maintenance, boolean edited) {
        return review(evaluation, rule, result, fatLoss, maintenance, edited, List.of(), null);
    }

    HybridReview review(TrainingProgressionService.Evaluation evaluation, ProtocolRegistry.Rule rule, Result result,
                  boolean fatLoss, boolean maintenance, boolean edited, Collection<ExerciseEligibilityFilter.Candidate> candidates,
                  java.util.function.Function<Plan,Result> validate) {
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
            aerobic = mode == Cycle.RECOVERY || mode == Cycle.BLOCK
                    ? "Preservar a recuperação antes de combinar estímulos."
                    : aerobic(ctx,result.plan(),candidates,preview.recovery().state()).description();
            if (fatLoss) alerts.add("Redução de massa gorda · combinar treino de força e resistência aeróbia conforme a tolerância. Sem garantia de perda de peso.");
        }
        return new HybridReview(VERSION, cycle, progress, aerobic, List.copyOf(alerts), weeks(mode,preview,maintenance,edited,ctx,rule,result,validate));
    }
}
