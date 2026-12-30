package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import lombok.RequiredArgsConstructor;
import java.util.*;

@org.springframework.stereotype.Service
@org.springframework.context.annotation.Profile("dev & !prod & !production")
@RequiredArgsConstructor
public class DevProfileCoverage {
    private final PrescriptionOrchestrator engine;
    private final ProtocolRegistry registry;
    public record Coverage(String profile,int eligible,Set<Pattern> gaps,List<String> issues,
                           boolean complete,boolean releaseProfile,Map<Integer,List<Integer>> seconds,
                           Set<Pattern> missingPairs,Set<Long> candidates) {}
    public Coverage measure(String profile, Context c){
        var pool=engine.currentCandidates(c);
        var rule=registry.require(c.protocolId());
        var main=pool.values().stream().filter(x->!TrainingQuality.core(x.id(),x.metadata())).toList();
        var gaps=new TreeSet<>(c.requiredPatterns());
        var pairs=new TreeSet<Pattern>();
        if(rule.paired()) pairs.addAll(c.requiredPatterns());
        for(var a:main){
            if(rule.phase()==OptPhase.MAXIMAL_STRENGTH && a.metadata().articulation()!=Articulation.MULTI_JOINT)continue;
            gaps.removeAll(a.metadata().patterns());
            if(rule.paired())for(var b:main)
                if(WeeklyPrescriptionPlanner.compatiblePair(a,b,rule,c)){
                    pairs.removeAll(a.metadata().patterns());
                    pairs.removeAll(b.metadata().patterns());
                }
        }
        var times=new TreeMap<Integer,List<Integer>>();
        var issues=new ArrayList<String>();
        for(int minutes:List.of(30,45,60,90)){
            var availability=c.availability().stream().map(a->new Availability(a.day(),minutes)).toList();
            var ctx=new Context(c.protocolId(),c.readiness(),c.experience(),c.recovery(),c.equipment(),
                    c.declaredConditions(),availability,c.requiredPatterns(),c.preferredIds(),c.latestTolerated(),
                    c.observedPowerVariants(),c.preferredFrequency(),c.highEffortIds(),c.weeklyGroups(), c.mainBlockDuration());
            var result=engine.generate(ctx);
            var quality=TrainingQuality.assess(result,pool);
            if(minutes==60)issues.addAll(quality.gaps());
            if(result.plan()!=null && quality.gaps().isEmpty())
                times.put(minutes,result.plan().sessions().stream().map(s->result.sessionSeconds().get(s.day())).toList());
        }
        if(rule.phase()==OptPhase.POWER && c.observedPowerVariants().isEmpty())issues.add("POWER_OBSERVATION_REQUIRED");
        return new Coverage(profile,pool.size(),gaps,issues,times.containsKey(60),TrainingQuality.v1Profile(c),times,pairs,pool.keySet());
    }
}
