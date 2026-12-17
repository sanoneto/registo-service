package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.core.env.Environment;
import java.util.*;
import java.nio.charset.StandardCharsets;

@Service @lombok.RequiredArgsConstructor @lombok.extern.slf4j.Slf4j
public class CatalogInsights {
    private final Environment env;
    private final CatalogEventRepository events;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseRepository exercises;
    private final ExerciseClassificationProposalRepository proposals;
    private final ObjectMapper json;
    private final ProtocolRegistry registry;
    private String scope(){
        var profiles=Arrays.asList(env.getActiveProfiles());
        if(profiles.contains("test"))return "TEST";
        if(profiles.contains("prod")||profiles.contains("production"))return "PROD";
        return profiles.contains("dev")?"DEV":"UNSPECIFIED";
    }
    int threshold(){return Math.clamp(env.getProperty("training.prescription.target-percent",Integer.class,95),1,100);}
    static String key(String id){return UUID.nameUUIDFromBytes(Objects.requireNonNullElseGet(id,()->UUID.randomUUID().toString()).getBytes(StandardCharsets.UTF_8)).toString();}
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void failure(String id,Context ctx,String reason,Map<Long,ExerciseEligibilityFilter.Candidate> pool){
        var info=base(ctx);
        info.put("reason",reason.matches("[A-Z_]{1,80}")?reason:"REVIEW_REQUIRED");
        if(pool!=null && (!pool.isEmpty() || reason.startsWith("INSUFFICIENT"))){
            for(var p:ctx.requiredPatterns())if(pool.values().stream().noneMatch(c->c.metadata().patterns().contains(p)))
                gap(info,ctx,p.name(),"","Padrão sem variante elegível");
        }
        record(id,info,reason.equals("TECHNICAL_ERROR")?"ERROR":"REFUSED");
    }
    private ObjectNode base(Context ctx){
        var x=json.createObjectNode().put("protocol",ctx.protocolId()).put("phase",registry.require(ctx.protocolId()).phase().name())
          .put("experience",ctx.experience().name()).put("goal",ctx.readiness().goal().name()).put("target",threshold());
        x.set("equipment",json.valueToTree(new TreeSet<>(ctx.equipment())));
        x.putArray("gaps");return x;
    }
    private void gap(ObjectNode data,Context ctx,String pattern,String muscle,String reason){
        var g=data.withArray("gaps").addObject();
        g.put("pattern",pattern).put("muscle",muscle).put("reason",reason)
          .put("phase",data.path("phase").asText()).put("goal",ctx.readiness().goal().name())
          .put("experience",ctx.experience().name()).set("equipment",data.path("equipment"));
        g.put("key",key(g.toString()));
    }
    void record(String id,ObjectNode info,String kind){
        events.save(new CatalogEvent(scope(),kind,key(id),null,info));
        log.info("catalogue kind={} env={} goal={} gaps={} reason={}",kind,scope(),info.path("goal"),info.path("gaps").size(),info.path("reason"));
    }
    public String generated(String id,Context ctx,Result result,Map<Long,ExerciseEligibilityFilter.Candidate> pool){
        var data=base(ctx);var days=data.putArray("days");var unique=new HashSet<Long>();int occurrences=0;
        var available=PrescriptionValidator.availability(ctx);boolean shortDay=false;
        for(var s:result.plan().sessions()){
            var ids=s.blocks().stream().flatMap(b->b.items().stream()).map(i->i.dose().exerciseId()).toList();
            unique.addAll(ids);occurrences+=ids.size();
            int target=available.get(s.day())*60,actual=result.sessionSeconds().get(s.day());
            var d=days.addObject().put("day",s.day().name()).put("seconds",actual).put("requested",target)
                .put("percent",100*actual/target).put("count",ids.size());
            if(100*actual<target*threshold()){shortDay=true;d.put("reason","A distribuição validada ficou abaixo do objetivo temporal.");}
        }
        data.put("distinct",unique.size()).put("repeats",occurrences-unique.size()).set("volume",json.valueToTree(result.muscleVolume()));
        if(ctx.readiness().goal()==Goal.HYPERTROPHY)for(var m:List.of(Muscle.BICEPS,Muscle.TRICEPS,Muscle.CALVES,Muscle.DELTOIDS,Muscle.PECTORALS,Muscle.LATISSIMUS_DORSI,Muscle.QUADRICEPS,Muscle.HAMSTRINGS,Muscle.GLUTEALS)){
            if(pool.values().stream().noneMatch(c->c.metadata().primaryMuscles().contains(m)))
                gap(data,ctx,"",m.name(),"Sem alternativa elegível de estímulo direto");
        }
        String note=shortDay?" Algumas sessões ficam abaixo de "+threshold()+"% do tempo disponível. Mantiveram-se a dose individual e os intervalos de recuperação.":"";
        if(shortDay && !data.path("gaps").isEmpty())note+=" O catálogo não cobre todos os grupos com trabalho direto.";
        data.put("reason",note.strip());record(id,data,"GENERATED");return note;
    }
    @Transactional(readOnly=true)
    public ObjectNode report(int page){
        var envName=scope();var data=json.createObjectNode().put("environment",envName).put("target",threshold());
        var history=data.putArray("history");
        for(var e:events.findByEnvironmentOrderByIdDesc(envName,PageRequest.of(page,30))){
            history.addObject().put("at",e.getHappenedAt().toString()).put("kind",e.getKind()).set("data",e.getPayload());
        }
        var decisions=new HashMap<String,CatalogEvent>();
        events.findByEnvironmentAndKindOrderByIdDesc(envName,"DECISION").forEach(e->decisions.putIfAbsent(e.getSubject(),e));
        var suggestions=data.putArray("suggestions");
        var gaps=events.gaps(envName);if(gaps.isEmpty())return data;
        var active=new HashMap<Long,String>();exercises.findAll().stream().filter(e->!e.isArchived()).forEach(e->active.put(e.getId(),e.getName()));
        var all=metadata.findAll();
        var pending=proposals.latestForCoverage();
        for(var gap:gaps){
            ObjectNode g;
            try{g=(ObjectNode)json.readTree(gap.getSample());}catch(Exception ex){throw new IllegalStateException("Invalid aggregate");}
            var decision=decisions.get(gap.getCode());
            if(decision!=null)g.set("decision",decision.getPayload());
            g.put("affected",gap.getAffected());var alternatives=g.putArray("alternatives");
            for(var row:all){
                var m=row.getMetadata();var name=active.get(row.getExerciseId());
                if(name==null||m==null||row.getState()==ExerciseCatalogMetadata.State.REJECTED)continue;
                if(m.primaryMuscles().stream().anyMatch(a->a.name().equals(g.path("muscle").asText()))
                ||m.patterns().stream().anyMatch(p->p.name().equals(g.path("pattern").asText())))
                    alternatives.add(name);
            }
            for(var p:pending){
                String name=active.get(p.getExerciseId());
                if(name==null||p.getProposal()==null)continue;
                var m=p.getProposal().path("metadata");
                boolean match=false;
                for(var field:List.of("primaryMuscles","patterns"))for(var tag:m.path(field))
                    if(tag.asText().equals(g.path(field.equals("patterns")?"pattern":"muscle").asText()))match=true;
                if(match && !alternatives.toString().contains(json.valueToTree(name).toString()))
                    alternatives.add(name+" (proposta)");
            }
            suggestions.add(g);
        }
        return data;
    }
    @Transactional
    public void decide(String code,String state,String name,String actor){
        if(!Set.of("EDIT","ACCEPT","REJECT").contains(state)||name==null||name.isBlank()||name.length()>120||
            events.gaps(scope()).stream().noneMatch(g->g.getCode().equals(code)))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        events.save(new CatalogEvent(scope(),"DECISION",code,actor,json.createObjectNode().put("key",code).put("state",state).put("name",name.strip())));
    }
}
