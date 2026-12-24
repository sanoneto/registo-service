package com.aneto.registo_horas_service.planos.service;
import java.util.*;
import java.nio.file.*;
import com.fasterxml.jackson.databind.*;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
public class ReviewEight {
 static final ObjectMapper json=new ObjectMapper();
 static final List<Candidate> rows=new ArrayList<>();
 static class Pool extends ExerciseEligibilityFilter {
  Pool(){super(null,null);}
  public Map<Long,Candidate> eligible(Context ctx,ProtocolRegistry.Rule r){
   Map<Long,Candidate> map=new TreeMap<>();
   for(var c:rows)try {
    if((boolean)check.invoke(this,c.id(),c.metadata(),ctx,r))map.put(c.id(),c);
   }catch(Exception e){throw new RuntimeException(e);}
   return map;
  }
 }
 static java.lang.reflect.Method check;
 public static void main(String[] args)throws Exception{
  check=ExerciseEligibilityFilter.class.getDeclaredMethod("isEligible",long.class,ExerciseMetadata.class,Context.class,ProtocolRegistry.Rule.class);
  check.setAccessible(true);
  var build=IntelligentPrescriptionTest.class.getDeclaredMethod("context",String.class,Goal.class,Level.class,int.class,int.class,Set.class,Set.class);
  build.setAccessible(true);
  var registry=new ProtocolRegistry();var opt=new OptPhasePolicy(registry,null);
  var eligibility=new Pool();
  var limits=new PrescriptionPolicy("proact-prescription-v1","25,20,20,15,10,5,5",8,12,10,"3,7,2","85,95,80");
  var duration=new SessionDurationCalculator();var volume=new MuscleVolumeCalculator();
  var validator=new PrescriptionValidator(opt,limits,duration,volume);
  var planner=new WeeklyPrescriptionPlanner(new ExerciseRanker(limits),duration,volume,validator,limits);
  var engine=new PrescriptionOrchestrator(registry,opt,eligibility,planner,validator,duration,volume);
  var policy=new HybridTrainingPolicy();
  var field=PrescriptionOrchestrator.class.getDeclaredField("hybrid");field.setAccessible(true);field.set(engine,policy);
  var kits=List.of(Set.<Equipment>of(),Set.of(Equipment.MAT,Equipment.RESISTANCE_BAND),Set.of(Equipment.DUMBBELL,Equipment.BENCH),EnumSet.allOf(Equipment.class));
  Map<Long,Candidate> input=new HashMap<>();
  for(var x:json.readTree(Path.of("review30-input.json").toFile())){
   long id=x.get("id").asLong();
   input.put(id,new Candidate(id,x.path("revision").asLong(),x.get("name").asText(),json.treeToValue(x.get("metadata"),ExerciseMetadata.class)));
  }
  var experiments=json.readTree(Path.of("p1-confirmada.json").toFile());
  if(experiments.size()!=1)throw new IllegalArgumentException("Expected one approved snapshot");
  for(var experiment:experiments){
   rows.clear();
   for(var id:experiment.get("ids"))rows.add(Objects.requireNonNull(input.get(id.asLong())));
   if(rows.stream().map(Candidate::id).distinct().count()!=rows.size()) throw new AssertionError();
   int count=0;
   for(String line:Files.readAllLines(Path.of("resultado.csv"))){
    String[] a=line.split(";");
    if(!a[4].equals("FULL"))continue;
    var rule=registry.rules().stream().filter(r->r.phase().name().equals(a[0])&&r.goals().contains(Goal.valueOf(a[1]))).findFirst().orElseThrow();
    var ctx=(Context)build.invoke(null,rule.id(),Goal.valueOf(a[1]),Level.valueOf(a[2]),75,3,kits.get(Integer.parseInt(a[3])),Set.of());
    var result=engine.generate(ctx);
    var base=engine.validateManual(ctx,policy.modulate(ctx,rule,RecoveryPolicy.State.READY,result.plan()));
    var mode=policy.cycle(ctx,rule,RecoveryPolicy.State.READY,3);
    var states=new TreeMap<String,Object>();
    for(var state:List.of(RecoveryPolicy.State.READY,RecoveryPolicy.State.REDUCED,RecoveryPolicy.State.SUSPEND,RecoveryPolicy.State.DELOAD)){
     var assessment=new RecoveryPolicy.Assessment("DEV",state,List.of(),0,Map.of(),null,null,null);
     var preview=new TrainingProgressionService.Preview(assessment,null,base,List.of(),false);
     var weeks=policy.weeks(policy.cycle(ctx,rule,state,3),preview,false,false,ctx,rule,base,plan->engine.validateManual(ctx,plan));
     states.put(state.name(),weeks);
    }
    var gaps=TrainingQuality.assess(base,engine.currentCandidates(ctx)).gaps();
    var report=Map.of("protocol",rule.id(),"mode",mode,"plan",base.plan(),"issues",base.issues(),"gaps",gaps,"seconds",base.sessionSeconds(),"weeks",states);
    json.writeValue(Path.of("plan-"+(++count)+".json").toFile(),report);
    System.out.println(count+" "+mode+" "+base.sessionSeconds()+" "+gaps+" "+base.issues());
   }
   if(count!=8)throw new AssertionError();
  }
 }
}
