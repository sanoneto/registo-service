package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.response.SessionGuide;
import com.aneto.registo_horas_service.planos.dto.response.SessionGuide.Phase;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import java.util.*;

final class GuidedSessionPlanner {
    private GuidedSessionPlanner() {}

    // Refer to the approved catalogue sequence. Preparation is never another work set.
    static Map<String, SessionGuide> build(Context context, Result result, List<TrainingDay> days,
                                            String protocol, Map<Long,Candidate> catalogue) {
        var guides = new LinkedHashMap<String,SessionGuide>();
        if (result.sessionDuration() == null || result.plan().sessions().size() != days.size()) return null;
        for (int i=0; i<days.size(); i++) {
            var day = days.get(i);
            var session = result.plan().sessions().get(i);
            var timing = result.sessionDuration().get(session.day());
            if (timing == null || !Objects.equals(result.sessionSeconds().get(session.day()), timing.totalSeconds())) return null;
            var phases = phases(context,session,timing,day,catalogue);
            if (phases.isEmpty() || phases.stream().mapToInt(Phase::seconds).sum()!=timing.totalSeconds()) return null;
            guides.put(day.getDay(),new SessionGuide(1, context.experience().name(),protocol,timing.totalSeconds(),phases));
        }
        return guides;
    }

    private static List<Phase> phases(Context c, Session session, Duration timing, TrainingDay day,
                                      Map<Long,Candidate> catalogue) {
        var groups = new EnumMap<Purpose,List<Integer>>(Purpose.class);
        int index=0;
        for (var block : session.blocks()) {
            for (var item : block.items()) {
                if (index>=day.getExercises().size() ||
                    !Objects.equals(day.getExercises().get(index).getExerciseId(),item.dose().exerciseId())) return List.of();
                groups.computeIfAbsent(block.purpose(),ignored->new ArrayList<>()).add(index++);
            }
        }
        if (index!=day.getExercises().size()) return List.of();
        var prep=session.preparation();
        int general=prep==null ? SessionDurationCalculator.WARM_UP_SECONDS : prep.general()*60;
        int mobility=prep==null ? 0 : prep.mobility()*60;
        int specific=timing.warmUpSeconds()-general-mobility;
        int warmBlocks=SessionDurationCalculator.phaseBlockSeconds(session,catalogue,Purpose.WARM_UP);
        int mobilityBlocks=SessionDurationCalculator.phaseBlockSeconds(session,catalogue,Purpose.MOBILITY);
        int main=timing.workSeconds()+timing.restSeconds()+timing.transitionSeconds()
                -timing.complementarySeconds()-warmBlocks-mobilityBlocks;
        if (main<0 || specific<0) return List.of();
        var phases=new ArrayList<Phase>();
        boolean limited=!c.declaredConditions().isEmpty() || c.recovery()==Recovery.REDUCED;
        String start=switch(c.experience()) {
            case LOW -> "Comece com o movimento leve indicado pelo especialista. Confirme os apoios e o espaço livre. Aumente o ritmo aos poucos, sem fadiga.";
            case MODERATE -> "Retome o aquecimento habitual aprovado. Aumente o ritmo de forma gradual, sem fadiga.";
            case HIGH -> "Aumente o ritmo progressivamente. Reserve o esforço para as séries prescritas.";
        };
        String limits=limited ? " Respeite as adaptações e os limites de amplitude indicados pelo especialista." : "";
        add(phases,"WARM_UP",general+warmBlocks,start+limits,groups.get(Purpose.WARM_UP));
        add(phases,"MOBILITY",mobility+mobilityBlocks,
            "Mobilize as articulações envolvidas no treino de hoje, sem carga. Siga a amplitude confortável indicada, sem forçar."+limits,groups.get(Purpose.MOBILITY));
        String ramp=timing.approachExercises().isEmpty() ? "" :
            " Aproximação apenas em "+String.join(" e ",timing.approachExercises())+
            ": 2 × 4 (por lado quando unilateral), cadência 2-0-2, carga leve e progressiva. Use o descanso prescrito. Não registe estas séries como trabalho.";
        String activation=prep!=null && prep.activation()>0 ? "Ensaie o padrão indicado com pouca resistência e controlo postural." : "";
        String setup="";
        if (groups.containsKey(Purpose.WORK)) {
            var first=day.getExercises().get(groups.get(Purpose.WORK).getFirst());
            if (first.getName()!=null) {
                String equipment=first.getEquipment();
                setup=" Prepare " + first.getName() + (equipment==null || equipment.isBlank() ? "" : " · "+equipment) + ".";
                if (c.experience().name().equals("LOW")) setup+=" Veja a demonstração antes de começar e confirme os apoios.";
            }
        }
        add(phases,"PREP",specific,(setup+" "+activation+ramp).trim()+limits,null);
        String goal=switch(c.readiness().goal()){
            case STRENGTH, POWER -> "Cumpra as pausas e a intenção de movimento prescritas.";
            case HYPERTROPHY -> "Siga a cadência e as repetições em reserva indicadas.";
            case ENDURANCE, FAT_LOSS -> "Mantenha o ritmo prescrito e respeite os intervalos.";
            default -> "Privilegie o controlo do movimento e os apoios indicados.";
        };
        String cue=switch(c.experience()){
            case LOW -> "Veja o vídeo e abra «Como executar». Confirme a posição inicial e o equipamento. Faça uma série de cada vez e registe a carga antes de avançar. ";
            case MODERATE -> "Confira a técnica e a carga anterior antes de cada exercício. ";
            case HIGH -> "Compare a execução com a última sessão sem alterar a dose. ";
        };
        add(phases,"WORK",main,cue+goal+limits,groups.get(Purpose.WORK));
        add(phases,"CORE",timing.complementarySeconds(),
            "Siga os exercícios complementares indicados. Mantenha os apoios e controle cada repetição."+limits,groups.get(Purpose.CORE));
        add(phases,"COOL_DOWN",timing.coolDownSeconds(),
            "Reduza o ritmo gradualmente até recuperar uma respiração confortável. Confira o registo da sessão.",null);
        return phases;
    }

    private static void add(List<Phase> phases,String key,int seconds,String cue,List<Integer> indices) {
        if (seconds>0 || indices!=null) phases.add(new Phase(key,seconds,cue,indices==null?List.of():List.copyOf(indices)));
    }
}
