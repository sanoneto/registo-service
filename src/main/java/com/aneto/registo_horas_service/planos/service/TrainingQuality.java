package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import java.time.DayOfWeek;
import java.util.*;

/** Experimental DEV policy. An eligible preview still requires professional assessment. */
public final class TrainingQuality {
    private TrainingQuality() {}

    static boolean v1Profile(Context context) {
        return "nasm_hipertrofia".equals(context.protocolId()) && context.readiness().goal() == Goal.HYPERTROPHY
                && context.readiness().capacity() == Capacity.INDEPENDENT && context.experience() == Level.HIGH
                && context.readiness().screening() == OptPhasePolicy.Screening.CLEARED
                && context.recovery() != null && !context.equipment().isEmpty();
    }

    private static String approachGuidance(Result result) {
        var days = new ArrayList<String>();
        for (var session : result.plan().sessions()) {
            var time = result.sessionDuration().get(session.day());
            if (time == null || time.approachExercises().isEmpty()) continue;
            days.add(session.day().getDisplayName(java.time.format.TextStyle.FULL,Locale.forLanguageTag("pt-PT"))+" ("+String.join(", ",time.approachExercises())+")");
        }
        if (days.isEmpty()) return "";
        return " Aproximação específica incluída no aquecimento de " + String.join(", ",days)
              + " — nos exercícios indicados, 2 × 4 repetições a ritmo 2-0-2 com carga leve e progressiva, abaixo da carga de trabalho. Respeite o descanso do exercício após cada série, sem chegar à fadiga.";
    }

    static String guidance(Context context, Result result) {
        return " · " + result.plan().sessions().size() + " sessões prescritas, " + context.requestedDays()
                + " pretendidas, " + context.availability().size() + " dias disponíveis."
                + " Aquecimento geral e específico — movimento leve e ensaio dos primeiros padrões sem carga, seguido de aproximação gradual."
                + approachGuidance(result)
                + " Prolongar se necessário antes de trabalho pesado. Não iniciar sem preparação suficiente."
                + " Retorno à calma — reduzir o ritmo gradualmente até recuperar."
                + " Intensidade — respeite a carga e o esforço prescritos (RIR: repetições em reserva, RPE: esforço percebido)."
                + " Progressão — mantenha a dose até reavaliação da técnica e tolerância."
                + " Recuperação — adie a sessão se não recuperou e interrompa se surgirem sintomas.";
    }

    // Restrict transfer to the reviewed variants. Never use these as an OPT strength/stability pair.
    static boolean core(long id, ExerciseMetadata m) {
        if (legacyControl(id,m)) return true;
        // New verified variants use their own approved phase/level, never a cross-phase waiver.
        return !m.patterns().isEmpty() && Set.of(Pattern.ANTI_EXTENSION,Pattern.ANTI_ROTATION,
                Pattern.ANTI_LATERAL_FLEXION).containsAll(m.patterns())
                && !m.primaryMuscles().isEmpty()
                && Set.of(Muscle.ABDOMINALS,Muscle.OBLIQUES).containsAll(m.primaryMuscles())
                && m.impact()==Level.LOW && m.contractions().contains(Contraction.ISOMETRIC)
                && Set.of(Laterality.ALTERNATING,Laterality.ASYMMETRIC,Laterality.UNILATERAL).contains(m.laterality());
    }

    static boolean legacyControl(long id, ExerciseMetadata m) {
        if (!m.optPhases().equals(Set.of(OptPhase.STABILIZATION_ENDURANCE))) return false;
        return ((id == 65 || id == 71) && m.patterns().contains(Pattern.ANTI_EXTENSION))
                || (id == 86 && m.patterns().contains(Pattern.ANTI_LATERAL_FLEXION))
                || (id == 196 && m.patterns().contains(Pattern.ANTI_ROTATION));
    }

    static boolean press(Set<Pattern> patterns) {
        return patterns.contains(Pattern.HORIZONTAL_PUSH) || patterns.contains(Pattern.VERTICAL_PUSH);
    }

    static int minimumGap(List<DayOfWeek> days) {
        int gap = 7;
        for (int i = 1; i < days.size(); i++)
            gap = Math.min(gap, days.get(i).getValue() - days.get(i-1).getValue());
        return Math.min(gap, 7 + days.getFirst().getValue() - days.getLast().getValue());
    }

    static boolean extraReserve(Context ctx, Candidate c) {
        var m=c.metadata();
        return ctx.highEffortIds().contains(c.id()) || Boolean.FALSE.equals(ctx.latestTolerated().get(c.id()))
                || m.stabilityDemand()==Level.HIGH || m.motorControlDemand()==Level.HIGH
                || (m.laterality()!=Laterality.BILATERAL && !Boolean.TRUE.equals(ctx.latestTolerated().get(c.id())));
    }

    record Target(int sets, int repetitions, int increase, int rest) {}
    static Target dose(Context ctx, Rule rule, Candidate c, PrescriptionPolicy.Limits limits) {
        var d = rule.sequence().getFirst();
        boolean conservative = ctx.recovery() == Recovery.REDUCED || ctx.experience() == Level.LOW
                || ctx.readiness().capacity() != Capacity.INDEPENDENT;
        boolean demanding = c.metadata().stabilityDemand() == Level.HIGH || c.metadata().motorControlDemand() == Level.HIGH;
        boolean growth = ctx.readiness().goal() == Goal.HYPERTROPHY;
        if (v1Profile(ctx)) demanding |= extraReserve(ctx,c);
        boolean trained = !conservative && ctx.experience() == Level.HIGH;
        boolean tolerated = Boolean.TRUE.equals(ctx.latestTolerated().get(c.id()));
        int sets = d.sets().min();
        if (trained && growth && !demanding && !ctx.highEffortIds().contains(c.id())
                && !Boolean.FALSE.equals(ctx.latestTolerated().get(c.id())) && limits.directSets() >= 4 * limits.muscleDays()) sets++;
        int reps = switch (rule.phase()) {
            case MUSCULAR_DEVELOPMENT -> demanding || conservative ? 8 : 10;
            case STRENGTH_ENDURANCE -> conservative ? 8 : 10;
            case STABILIZATION_ENDURANCE -> trained && !demanding ? 15 : 12;
            case MAXIMAL_STRENGTH, POWER -> conservative ? 2 : 3;
        };
        int increase = trained && tolerated && !demanding && d.percent1rm().min()+5 <= limits.maxPercent1rm() ? 5 : 0;
        int rest = ctx.highEffortIds().contains(c.id()) || demanding || conservative || d.percent1rm().min() >= 85 ? rule.restAfterBlockSeconds().max()
                : Math.clamp(growth ? 75 : 45, rule.restAfterBlockSeconds().min(), rule.restAfterBlockSeconds().max());
        return new Target(Math.min(sets,d.sets().max()),reps,increase,rest);
    }

    static int reps(Dose d, Target target) {
        return Math.clamp(target.repetitions(), d.reps().min(), d.reps().max());
    }
    static int intensity(Dose d, Target target) {
        return Math.min(d.percent1rm().max(), d.percent1rm().min() + target.increase());
    }

    static Block accessory(Candidate c, Context ctx, Rule rule) {
        boolean light = ctx.recovery() == Recovery.REDUCED || ctx.experience() != Level.HIGH
                || ctx.readiness().capacity() != Capacity.INDEPENDENT
                || rule.phase() == OptPhase.MAXIMAL_STRENGTH || rule.phase() == OptPhase.POWER;
        boolean hold = PrescriptionValidator.isIsometric(c);
        var dose = new OptPhasePolicy.ExerciseDose(c.id(), c.revision(), Role.CONTROL, light ? 1 : 2,
                hold ? 1 : light ? 4 : 6, c.metadata().laterality()==Laterality.ASYMMETRIC ? Tempo.CONTROLLED_202 : Tempo.CONTROLLED_421, null, false);
        return new Block(Purpose.CORE, List.of(new Item(dose, hold ? (light ? 10 : 20) : 0)), 0, 45);
    }

    static void addCore(Context ctx, Rule rule, Map<Long,Candidate> catalogue, List<Session> sessions,
                        List<Selection> selections, Map<DayOfWeek,Integer> available, PrescriptionPolicy.Limits limits,
                        SessionDurationCalculator duration, PrescriptionValidator validator) {
        var used = new HashSet<Long>();
        for (var session : sessions) {
            if (session.blocks().size() >= 30) continue;
            // Accessory placement may prioritise trunk sessions. Resolve the original calendar
            // position so exercise variety never overrides an explicit abdominal focus.
            boolean abdominals = ctx.weeklyGroups() != null && ctx.weeklyGroups()
                    .get((int) sessions.stream().filter(day -> day.day().compareTo(session.day()) < 0).count())
                    .contains("ABDOMINAIS");
            var options = catalogue.values().stream().filter(c -> core(c.id(),c.metadata()))
                    .filter(c -> !Boolean.FALSE.equals(ctx.latestTolerated().get(c.id())))
                    .sorted(Comparator.comparing((Candidate c) -> abdominals && !c.metadata().primaryMuscles().contains(Muscle.ABDOMINALS))
                            .thenComparing(c -> used.contains(c.id()))
                            .thenComparing(c -> ctx.highEffortIds().contains(c.id()))
                            .thenComparing(c -> !ctx.preferredIds().contains(c.id()))
                            .thenComparing(c -> !Boolean.TRUE.equals(ctx.latestTolerated().get(c.id()))).thenComparingLong(Candidate::id)).toList();
            for (var c : options) {
                session.blocks().add(accessory(c,ctx,rule));
                if (duration.calculate(session,catalogue).totalSeconds() <= available.get(session.day())*60
                        && validator.volumeIssues(sessions,catalogue,limits).isEmpty()) {
                    used.add(c.id());
                    selections.add(new Selection(session.day(),c.id(),c.revision(),c.name(),0,
                            List.of(new Factor("CORE",0,"CONTROL_PER_SIDE_AFTER_PRIMARY_WORK"))));
                    break;
                }
                session.blocks().removeLast();
            }
        }
    }

    public static List<Pattern> coveragePatterns() {
        return List.of(Pattern.SQUAT, Pattern.HINGE, Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PULL,
                Pattern.VERTICAL_PUSH, Pattern.VERTICAL_PULL);
    }

    public record Assessment(String status, List<String> gaps) {}
    public static Assessment assess(Result result, Map<Long,Candidate> catalogue) {
        if (result.plan()==null) return new Assessment(result.status(),result.issues());
        return assessPlan(result.plan(),catalogue);
    }
    static Assessment assessPlan(Plan proposal, Map<Long,Candidate> catalogue) {
        var patterns = EnumSet.noneOf(Pattern.class);
        var muscles = EnumSet.noneOf(Muscle.class);
        var gaps = new ArrayList<String>();
        boolean trunk = false;
        for (var session : proposal.sessions()) for (var block : session.blocks()) {
            if (block.purpose()==Purpose.CORE) trunk=true;
            if (block.purpose()!=Purpose.WORK) continue;
            for (var item : block.items()) {
                var m = catalogue.get(item.dose().exerciseId()).metadata();
                patterns.addAll(m.patterns());
                muscles.addAll(m.primaryMuscles());
            }
        }
        for (var pattern : coveragePatterns()) if (!patterns.contains(pattern)) gaps.add("MISSING_"+pattern);
        if (!muscles.contains(Muscle.HAMSTRINGS)) gaps.add("NO_DIRECT_HAMSTRINGS");
        if (!trunk) gaps.add("NO_CORE");
        return new Assessment(gaps.isEmpty() ? "PROFESSIONAL_REVIEW_REQUIRED" : "INCOMPLETE_COVERAGE",List.copyOf(gaps));
    }
}
