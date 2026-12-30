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
        var prep=c.mainBlockDuration() ? SessionDurationCalculator.guidedPreparation(c,session) : session.preparation();
        int general=prep==null ? SessionDurationCalculator.WARM_UP_SECONDS : prep.general()*60;
        int mobility=prep==null ? 0 : prep.mobility()*60;
        int specific=timing.warmUpSeconds()-general-mobility;
        int warmBlocks=SessionDurationCalculator.phaseBlockSeconds(session,catalogue,Purpose.WARM_UP);
        int mobilityBlocks=SessionDurationCalculator.phaseBlockSeconds(session,catalogue,Purpose.MOBILITY);
        int main=timing.workSeconds()+timing.restSeconds()+timing.transitionSeconds()
                -timing.complementarySeconds()-warmBlocks-mobilityBlocks;
        if (c.mainBlockDuration() && (warmBlocks>0 || mobilityBlocks>0)) {
            // The transition into WORK and the final recovery of the prior phase belong to preparation.
            int workOnly=new SessionDurationCalculator().mainSeconds(session,catalogue);
            if(mobilityBlocks>0) mobilityBlocks+=main-workOnly;
            else warmBlocks+=main-workOnly;
            main=workOnly;
        }
        if (main<0 || specific<0) return List.of();
        var phases=new ArrayList<Phase>();
        boolean limited=!c.declaredConditions().isEmpty() || c.recovery()==Recovery.REDUCED;
        String start=switch(c.experience()) {
            case LOW -> "Comece com o movimento leve indicado pelo especialista. Confirme os apoios e o espaço livre. Aumente o ritmo aos poucos, sem fadiga.";
            case MODERATE -> "Retome o aquecimento habitual aprovado. Aumente o ritmo de forma gradual, sem fadiga.";
            case HIGH -> "Aumente o ritmo progressivamente. Reserve o esforço para as séries prescritas.";
        };
        String limits=limited ? " Respeite as adaptações e os limites de amplitude indicados pelo especialista." : "";
        if(c.mainBlockDuration()){
            var work=groups.get(Purpose.WORK);
            if(work==null || work.isEmpty())return List.of();
            var first=day.getExercises().get(work.getFirst());
            var muscles=session.blocks().stream().filter(b->b.purpose()==Purpose.WORK)
                    .flatMap(b->b.items().stream()).map(i->catalogue.get(i.dose().exerciseId()))
                    .flatMap(ex->ex.metadata().primaryMuscles().stream()).collect(java.util.stream.Collectors.toSet());
            boolean legs=muscles.stream().anyMatch(m->switch(m){
                case GLUTEALS,QUADRICEPS,HAMSTRINGS,CALVES,ADDUCTORS,HIP_FLEXORS,TIBIALIS_ANTERIOR -> true;
                default -> false;
            });
            boolean upper=muscles.stream().anyMatch(m->switch(m){
                case PECTORALS,DELTOIDS,BICEPS,TRICEPS,TRAPEZIUS,FOREARMS,ROTATOR_CUFF,LATISSIMUS_DORSI,RHOMBOIDS -> true;
                default -> false;
            });
            String joints=legs && upper ? "flexão dos tornozelos com apoio, flexão da anca e círculos dos ombros" :
                    legs ? "flexão dos tornozelos com apoio, flexão suave dos joelhos e círculos da anca" :
                    upper ? "círculos dos ombros, aproximação das omoplatas e flexão dos cotovelos" :
                    "inclinação pélvica, rotação torácica e mobilização dos ombros";
            start="Marcha no lugar "+(upper?"com balanço suave dos braços":"com elevação baixa e alternada dos joelhos")+
                    " · 1 × "+prep.general()+" min. "+start;
            add(phases,"WARM_UP",general+warmBlocks,start+limits,groups.get(Purpose.WARM_UP));
            add(phases,"MOBILITY",mobility+mobilityBlocks,"1 × 60 s por movimento: "+joints+
                    ". Alterne os lados, sem carga nem dor."+limits,groups.get(Purpose.MOBILITY));
            String ramp=timing.approachExercises().isEmpty() ? "" :
                    " Aproximação em "+String.join(" e ",timing.approachExercises())+
                    ": 2 × 4, por lado se unilateral, cadência 2-0-2. Carga leve e progressiva, com as pausas prescritas.";
            add(phases,"PREP",specific,"Estabilização do tronco com respiração contínua · 1 × 60 s. Ensaio sem carga de "+
                    first.getName()+" · 1 × 60 s. Mantenha os apoios estáveis."+ramp+limits,null);
        } else {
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
        }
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
        int requested=c.mainBlockDuration() ? PrescriptionValidator.availability(c).get(session.day())*60 : 0;
        String note=c.mainBlockDuration() && main<requested ? " Meta de "+requested/60+
                " min. A dose validada fica aquém da meta. Reveja o volume e o equipamento com o especialista." : "";
        add(phases,"WORK",main,cue+goal+limits+note,groups.get(Purpose.WORK));
        add(phases,"CORE",timing.complementarySeconds(),
            c.mainBlockDuration() && !groups.containsKey(Purpose.CORE)
                    ? "Controlo postural em pé com apoio · 1 × 60 s. Alinhe o tronco, relaxe os ombros e respire sem prender o ar."+limits
                    : "Siga os exercícios complementares indicados. Mantenha os apoios e controle cada repetição."+limits,groups.get(Purpose.CORE));
        add(phases,"COOL_DOWN",timing.coolDownSeconds(),
            c.mainBlockDuration() ? "Marcha lenta · 1 × 2 min. Respiração confortável em posição apoiada · 1 × 60 s."+limits :
            "Reduza o ritmo gradualmente até recuperar uma respiração confortável. Confira o registo da sessão.",null);
        return phases;
    }

    private static void add(List<Phase> phases,String key,int seconds,String cue,List<Integer> indices) {
        if (seconds>0 || indices!=null) phases.add(new Phase(key,seconds,cue,indices==null?List.of():List.copyOf(indices)));
    }
}
