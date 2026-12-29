package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.modelos.NutritionRevision;
import com.aneto.registo_horas_service.planos.repository.NutritionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NutritionService {
    public record Food(int id,String name,int kcal,double protein,double carbs,double fats){}
    public record Portion(int id,double grams){}
    public record Meal(String time,String name,String description,List<Portion> portions){}
    public record Draft(String strategy,String considerations,List<Meal> meals,NutritionEngine.Rules rules){
        public Draft(String strategy,String considerations,List<Meal> meals){this(strategy,considerations,meals,null);}
    }
    public record Totals(int kcal,double protein,double carbs,double fats){}
    public record Result(Draft draft,List<Totals> meals,Totals daily,String source){}
    public enum Action { DRAFT, VALIDATED, PUBLISHED }
    public record Command(int expectedVersion,Action action,Draft draft,boolean checked){}
    public record Revision(int version,String status,Instant recordedAt,Result result){}
    public record View(boolean edit,boolean accredited,List<Food> foods,List<Revision> revisions,Map<Integer,String> groups){}

    private final NutritionRepository repository;
    private final TrainingExecutionAuthorization authorization;
    private final ObjectMapper json;
    private final com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage storage;
    private final List<Food> foods;

    public NutritionService(NutritionRepository repository,TrainingExecutionAuthorization authorization,ObjectMapper json,com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage storage) throws IOException {
        this.storage=storage;
        this.repository=repository;
        this.authorization=authorization;
        this.json=json;
        try(var in=new ClassPathResource("nutrition/sr-legacy-2018.json").getInputStream()){
            foods=List.of(json.readValue(in, Food[].class));
        }
    }

    List<Food> catalogue(){return foods;}
    private boolean editor(PlanoResponseDTO plan,Authentication actor){
        return authorization.isAssignedSpecialist(plan,actor);
    }

    @Transactional(readOnly=true)
    public View view(UUID id,Authentication actor){
        var plan=authorization.requirePlanRead(id.toString(),actor);
        boolean edit=editor(plan,actor);
        var revisions=repository.findByPlanIdOrderByVersionDesc(id).stream()
                .filter(r->edit || (r.getStatus().equals("PUBLISHED") && plan.isContaAssociada()
                        && r.getSubject()!=null && Objects.equals(r.getSubject(),plan.getNomeAluno()) && authorization.isOwner(plan,actor)))
                .map(r->new Revision(r.getVersion(),r.getStatus(),r.getRecordedAt(),decode(r))).toList();
        return new View(edit,edit && plan.isContaAssociada() && repository.accredited(UUID.fromString(actor.getName())),
                foods,revisions,Map.copyOf(NutritionEngine.GROUPS));
    }

    @Transactional(readOnly=true)
    public NutritionEngine.Proposal prepare(UUID id,Authentication actor,NutritionEngine.Input input){
        var plan=authorization.requirePlanAccess(id.toString(),actor);
        if(!editor(plan,actor))throw authorization.inaccessiblePlan();
        var profile=storage.load(plan.getLink()).orElseThrow(NutritionService::invalid).getUserProfile();
        return NutritionEngine.propose(profile,input,foods,this);
    }

    @Transactional
    public Revision apply(UUID id,Authentication actor,Command cmd){
        var author=UUID.fromString(authorization.requireIdentity(actor));
        var plan=authorization.loadPlan(id,true);
        if(!editor(plan,actor))throw authorization.inaccessiblePlan();
        if(cmd==null||cmd.action()==null)throw invalid();
        var rows=repository.findByPlanIdOrderByVersionDesc(id);
        var last=rows.isEmpty()?null:rows.getFirst();
        if(cmd.expectedVersion()!=(last==null?0:last.getVersion()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Versão desatualizada.");
        Result result;
        if(cmd.action()==Action.DRAFT){
            result=calculate(cmd.draft(),false);
        } else {
            if(!plan.isContaAssociada()||plan.getNomeAluno()==null||!repository.accredited(author))
                throw authorization.inaccessiblePlan();
            if(!cmd.checked()||cmd.draft()!=null||last==null||!Objects.equals(last.getSubject(),plan.getNomeAluno())
                    ||!(cmd.action()==Action.VALIDATED?"DRAFT":"VALIDATED").equals(last.getStatus())) throw invalid();
            result=decode(last);
            if(!result.equals(calculate(result.draft(),true)))throw invalid();
        }
        if(result.draft().rules()!=null){
            var rules=result.draft().rules();
            var profile=storage.load(plan.getLink()).orElseThrow(NutritionService::invalid).getUserProfile();
            var expected=NutritionEngine.propose(profile,rules.input(),foods,this).result().draft().rules();
            if(!expected.equals(rules))throw invalid();
        }
        try {
            var row=new NutritionRevision(UUID.randomUUID(),id,cmd.expectedVersion()+1,author,
                    plan.getNomeAluno(),Instant.now(),cmd.action().name(),json.writeValueAsString(result));
            repository.saveAndFlush(row);
            return new Revision(row.getVersion(),row.getStatus(),row.getRecordedAt(),result);
        } catch(JsonProcessingException ex){throw new IllegalStateException("Falha ao guardar a versão.");}
    }

    private Result decode(NutritionRevision r){
        try{return json.readValue(r.getPayload(),Result.class);}
        catch(JsonProcessingException ex){throw new IllegalStateException("Versão nutricional ilegível.");}
    }
    private static ResponseStatusException invalid(){
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Reveja as refeições, o horário, a estratégia e a confirmação.");
    }
    private static boolean text(String s,int max){
        return s!=null && s.length()<=max && s.chars().noneMatch(Character::isISOControl);
    }
    private static double tenth(double n){return Math.round(n*10)/10.0;}
    Result calculate(Draft draft,boolean complete){
        if(draft==null||!text(draft.strategy(),350)||!text(draft.considerations(),500)
                || draft.meals()==null||draft.meals().isEmpty()||draft.meals().size()>12
                ||complete&&(draft.strategy().isBlank()||draft.considerations().isBlank()))throw invalid();
        var totals=new ArrayList<Totals>();
        var times=new HashSet<String>();
        for(var meal:draft.meals()){
            if(meal==null||!text(meal.time(),5)||!meal.time().matches("([01]\\d|2[0-3]):[0-5]\\d")
                    ||!times.add(meal.time())||!text(meal.name(),80)||meal.name().isBlank()
                    ||!text(meal.description(),350)||meal.portions()==null||meal.portions().isEmpty()
                    ||meal.portions().size()>30)throw invalid();
            double kcal=0,p=0,c=0,f=0;
            for(var portion:meal.portions()){
                if(portion==null||!Double.isFinite(portion.grams())||portion.grams()<1||portion.grams()>3000
                        ||portion.grams()!=Math.rint(portion.grams()))throw invalid();
                Food food=foods.stream().filter(x->x.id()==portion.id()).findFirst().orElseThrow(NutritionService::invalid);
                double scale=portion.grams()/100;
                kcal+=food.kcal()*scale;
                p+=food.protein()*scale;
                c+=food.carbs()*scale;
                f+=food.fats()*scale;
            }
            totals.add(new Totals((int)Math.round(kcal),tenth(p),tenth(c),tenth(f)));
        }
        var daily=new Totals(totals.stream().mapToInt(Totals::kcal).sum(),
                tenth(totals.stream().mapToDouble(Totals::protein).sum()),
                tenth(totals.stream().mapToDouble(Totals::carbs).sum()),
                tenth(totals.stream().mapToDouble(Totals::fats).sum()));
        NutritionEngine.validate(draft.rules(),daily,draft,complete);
        return new Result(draft,totals,daily,"USDA SR Legacy 2018");
    }
}
