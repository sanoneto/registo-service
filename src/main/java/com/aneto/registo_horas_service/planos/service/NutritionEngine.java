package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.enums.Gender;
import com.aneto.registo_horas_service.planos.service.NutritionService.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.text.Normalizer;
import java.util.*;

public final class NutritionEngine {
    public enum Activity { INACTIVE, LOW, ACTIVE, VERY_ACTIVE }
    public record Input(Activity activity, List<String> times, Set<Integer> excluded, Set<Integer> preferred,
                 Set<String> restrictions, boolean screened) {}
    public record Rules(int energy, Activity activity, List<Integer> allowed, Input input, String version) {}
    public record Proposal(Result result, Map<Integer,String> groups) {}
    private static final Set<Integer> DAIRY=Set.of(170894,170872,167703,170886,171269);
    private static final Set<Integer> MEAT=Set.of(171477,168250);
    private static final Set<Integer> FISH=Set.of(175168,171956,173709,175139);
    private static final Set<Integer> NUTS=Set.of(170567,170187,170162,172430);
    private static final Set<Integer> GLUTEN=Set.of(172688,168928,169700,170285,173904);
    private static final Map<String,Set<Integer>> EXCLUSIONS=Map.ofEntries(
            Map.entry("leite",DAIRY),Map.entry("lactose",DAIRY),Map.entry("laticinios",DAIRY),
            Map.entry("trigo",GLUTEN),Map.entry("gluten",GLUTEN),Map.entry("soja",Set.of(172467,172475)),
            Map.entry("ovo",Set.of(173424)),Map.entry("ovos",Set.of(173424)),Map.entry("peixe",FISH),
            Map.entry("frutos secos",NUTS),Map.entry("frutos de casca rija",NUTS),Map.entry("amendoim",Set.of(172430)),
            Map.entry("carne",MEAT),Map.entry("porco",Set.of(168250)));
    static final Map<Integer,String> GROUPS=new HashMap<>();
    static {
        group("fruta",173944,171688,167776,169097,167762,171711,168153,169928,169949,174683,169124,169092,167765,169910,167755);
        group("horticolas",169967,170393,170457,168462,169249,168409,170108,170397,169975,169291,169141);
        group("cereal",169704,168917,169700,168928,168483,170686,170285,170438);
        group("pao",173904,172688);
        group("proteina",171477,175168,168250,171956,172475,172467,173424);
        group("leguminosa",172421,173757,173735,175194,170420);
        group("lanche",170894,170886,171269,170872);
        group("gordura",171413,171705);
        group("oleaginosa",170567,170187,170162);
    }
    private static void group(String key,int... ids){for(int id:ids) GROUPS.put(id,key);}
    private static ResponseStatusException refuse(String error){return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,error);}
    private static String norm(String text){
        return Normalizer.normalize(Objects.toString(text,""),Normalizer.Form.NFD)
                .replaceAll("\\p{M}","").strip().toLowerCase(Locale.ROOT);
    }

    // Health Canada DRI, maintenance EER age >=19. Daily activity includes training.
    static int energy(UserProfileRequest p,Activity category) {
        if(p==null||category==null||p.getGender()==null||p.getGender()==Gender.OTHER||p.getAge()==null||p.getAge()<19
                ||p.getWeightKg()==null||p.getHeightCm()==null||p.getAge()>100
                ||!(p.getHeightCm()>=120&&p.getHeightCm()<=230&&p.getWeightKg()>=35&&p.getWeightKg()<=200))
            throw refuse("PROFILE");
        double[][] coefficients=p.getGender()==Gender.MALE?
                new double[][]{{753.07,10.83,6.50,14.10},{581.47,10.83,8.30,14.94},{1004.82,10.83,6.52,15.91},{-517.88,10.83,15.61,19.11}}:
                new double[][]{{584.90,7.01,5.72,11.71},{575.77,7.01,6.60,12.14},{710.25,7.01,6.54,12.34},{511.83,7.01,9.07,12.56}};
        double[] a=coefficients[category.ordinal()];
        return (int)Math.round(a[0]-a[1]*p.getAge()+a[2]*p.getHeightCm()+a[3]*p.getWeightKg());
    }

    private static void exclude(String term,Set<Integer> blocked,List<Food> foods){
        String value=norm(term).replaceFirst("^(sem |intolerancia a |alergia a )","");
        if(Set.of("","nenhum","nenhuma","nenhumas","nao","nenhuns","sem restricoes","sem alergias","sem intolerancias").contains(norm(term))){
            return;
        }
        if(Set.of("vegetariano","vegetariana","vegan","vegano","vegana").contains(value)){
            blocked.addAll(MEAT);blocked.addAll(FISH);
            if(value.startsWith("vegan")){blocked.addAll(DAIRY);blocked.add(173424);}
        }else if(EXCLUSIONS.containsKey(value))blocked.addAll(EXCLUSIONS.get(value));
        else {
            var match=foods.stream().filter(f->norm(f.name()).equals(value)).findFirst().orElseThrow(()->refuse("RESTRICTION"));
            blocked.add(match.id());
        }
    }

    static Map<Integer,Food> permitted(UserProfileRequest p,Input input,List<Food> foods) {
        if(input==null||!input.screened()||input.excluded()==null||input.preferred()==null||input.restrictions()==null
                ||input.restrictions().size()>20||input.excluded().size()>foods.size()||input.preferred().size()>foods.size())throw refuse("SCREEN");
        var blocked=new HashSet<>(input.excluded());
        var profile=p.getFoodPreferences();
        if(profile!=null)for(String line:new String[]{profile.allergies(),profile.restrictions()})
            if(line!=null)for(String term:line.split("[,;]"))exclude(term,blocked,foods);
        for(String term:input.restrictions()){
            if(term==null||term.length()>50)throw refuse("RESTRICTION");
            exclude(term,blocked,foods);
        }
        var allowed=new LinkedHashMap<Integer,Food>();
        for(var f:foods)if(!blocked.contains(f.id())&&GROUPS.containsKey(f.id()))allowed.put(f.id(),f);
        if(!allowed.keySet().containsAll(input.preferred()))throw refuse("RESTRICTION");
        return allowed;
    }

    private record Slot(int meal,Food food,int low,int high){}
    private final Map<Integer,Food> allowed;
    private final Set<Integer> preferred;
    private final Map<Integer,Integer> used=new HashMap<>();
    private final List<Slot> slots=new ArrayList<>();

    private NutritionEngine(Map<Integer,Food> allowed,Set<Integer> preferred){
        this.allowed=allowed;
        this.preferred=preferred;
    }
    private void add(int i,String group,int low,int high){
        var f=allowed.values().stream().filter(x->group.equals(GROUPS.get(x.id())))
                .min(Comparator.comparingInt((Food x)->used.getOrDefault(x.id(),0)*6-(preferred.contains(x.id())?5:0)
                        +(i==0&&group.equals("proteina")&&!Set.of(173424,172475,172467).contains(x.id())?3:0)
                        +(group.equals("cereal")&&x.kcal()<105?2:0))
                        .thenComparingInt(Food::id)).orElseThrow(()->refuse("COVERAGE"));
        used.merge(f.id(),1,Integer::sum);
        slots.add(f.id()==171705 ? new Slot(i,f,40,120) : new Slot(i,f,low,high));
    }
    private boolean has(String group){return allowed.keySet().stream().anyMatch(id->group.equals(GROUPS.get(id)));}
    private static double loss(double k,double p,double c,double f,double target,double protein){
        return 60*Math.pow((k-target)/target,2)+Math.pow((p-protein)/protein,2)
                +Math.pow((c*4/target-.52)/.52,2)+Math.pow((f*9/target-.30)/.30,2);
    }
    private int[] fit(int kcal,double protein){
        int[] grams=slots.stream().mapToInt(Slot::low).toArray();
        double k=0,p=0,c=0,f=0;
        for(var s:slots){
            double q=s.low()/100d;
            k+=s.food().kcal()*q;p+=s.food().protein()*q;c+=s.food().carbs()*q;f+=s.food().fats()*q;
        }
        // Deterministic bounded coordinate descent, with a small penalty for extreme portions.
        for(int pass=0;pass<1500;pass++){
            int index=-1,delta=0;
            double best=0;
            for(int j=0;j<slots.size();j++){
                var s=slots.get(j);
                var a=s.food();
                int step=s.high()<=45?1:5;
                for(int d=-step;d<=step;d+=2*step){
                    int proposed=grams[j]+d;
                    if(proposed<s.low()||proposed>s.high())continue;
                    double q=d/100d;
                    double diff=loss(k+a.kcal()*q,p+a.protein()*q,c+a.carbs()*q,f+a.fats()*q,kcal,protein)
                            -loss(k,p,c,f,kcal,protein)
                            +.002*(Math.pow((double)(proposed-s.low())/(s.high()-s.low()),2)
                            -Math.pow((double)(grams[j]-s.low())/(s.high()-s.low()),2));
                    if(diff<best-1e-10){best=diff;index=j;delta=d;}
                }
            }
            if(index<0)break;
            var a=slots.get(index).food();double q=delta/100d;
            grams[index]+=delta;k+=a.kcal()*q;p+=a.protein()*q;c+=a.carbs()*q;f+=a.fats()*q;
        }
        return grams;
    }
    static Proposal propose(UserProfileRequest p,Input input,List<Food> foods,NutritionService calculator){
        if(p==null||input==null||p.getClinicalScreening()==null||!Boolean.FALSE.equals(p.getClinicalScreening().knownCondition())
                ||!Boolean.FALSE.equals(p.getClinicalScreening().concerningSymptoms())
                ||p.getPathology()!=null&&!p.getPathology().isBlank()&&!Set.of("nenhuma","nao","sem patologias").contains(norm(p.getPathology()))
                ||p.getMedicalReportText()!=null&&!p.getMedicalReportText().isBlank())throw refuse("SCREEN");
        int energy=energy(p,input.activity());
        var times=input.times();
        if(times==null||times.size()<3||times.size()>6||times.stream().anyMatch(t->t==null||!t.matches("([01]\\d|2[0-3]):[0-5]\\d"))
                ||new HashSet<>(times).size()!=times.size()||!times.equals(times.stream().sorted().toList())
                ||p.getMealsPerDay()!=null&&p.getMealsPerDay()!=times.size())throw refuse("TIMES");
        var allowed=permitted(p,input,foods);
        var favorites=new HashSet<>(input.preferred());
        var likes=p.getFoodPreferences()==null?"":norm(p.getFoodPreferences().likes());
        for(String like:likes.split("[,;]"))if(like.strip().length()>=3)
            for(var food:allowed.values())if(norm(food.name()).contains(like.strip()))favorites.add(food.id());
        var engine=new NutritionEngine(allowed,favorites);
        var names=new ArrayList<String>();
        int lunch=1;
        for(int i=2;i<times.size()-1;i++)
            if(Math.abs(java.time.LocalTime.parse(times.get(i)).toSecondOfDay()-13*3600)
                    < Math.abs(java.time.LocalTime.parse(times.get(lunch)).toSecondOfDay()-13*3600))lunch=i;
        for(int i=0;i<times.size();i++){
            if(i==lunch||i==times.size()-1){
                names.add(i==lunch?"Almoço":"Jantar");
                engine.add(i,"proteina",85,180);
                engine.add(i,"cereal",120,350);
                engine.add(i,"horticolas",100,200);
                engine.add(i,"leguminosa",60,160);
                engine.add(i,"gordura",10,25);
            }else{
                names.add(i==0?"Pequeno-almoço":"Lanche");
                engine.add(i,"fruta",90,200);
                if(i==0||times.size()<5){
                    if(engine.has("pao"))engine.add(i,"pao",40,120);
                    else engine.add(i,"cereal",80,190);
                }
                if(engine.has("lanche"))engine.add(i,"lanche",120,240);
                else if(i==0)engine.add(i,"proteina",60,130);
                if(engine.has("oleaginosa"))engine.add(i,"oleaginosa",10,30);
            }
        }
        double target=Math.min(energy*.22/4,Math.max(energy*.15/4,p.getWeightKg()*1.5));
        int[] grams=engine.fit(energy,target);
        var meals=new ArrayList<Meal>();
        for(int i=0;i<times.size();i++){
            var items=new ArrayList<Portion>();
            for(int j=0;j<grams.length;j++){
                var s=engine.slots.get(j);
                if(s.meal()==i)items.add(new Portion(s.food().id(),grams[j]));
            }
            meals.add(new Meal(times.get(i),names.get(i),"Porções em peso comestível",items));
        }
        var rules=new Rules(energy,input.activity(),List.copyOf(allowed.keySet()),input,"EER-DRI-2023-v1");
        String activity=switch(input.activity()){case INACTIVE->"inativo";case LOW->"pouco ativo";case ACTIVE->"ativo";case VERY_ACTIVE->"muito ativo";};
        var draft=new Draft("Estimativa de manutenção · "+energy+" kcal/dia",
                "DRI 2023 · idade, sexo, altura, peso e nível diário "+activity+" (treino incluído). Sem défice ou excedente automático. Rever tolerância, composição, evolução e adequação ao objetivo antes de validar.",
                meals,rules);
        var result=calculator.calculate(draft,true);
        return new Proposal(result,Map.copyOf(GROUPS));
    }
    static void validate(Rules rules,Totals total, Draft draft, boolean complete){
        if(rules==null)return;
        if(!"EER-DRI-2023-v1".equals(rules.version())||rules.activity()==null||rules.allowed()==null
                ||rules.allowed().size()>GROUPS.size()||!GROUPS.keySet().containsAll(rules.allowed())
                ||draft.meals().stream().flatMap(m->m.portions().stream()).anyMatch(p->!rules.allowed().contains(p.id())))throw refuse("RESTRICTION");
        if(!complete)return;
        double kcal=total.kcal(),protein=total.protein()*4/kcal,carb=total.carbs()*4/kcal,fat=total.fats()*9/kcal;
        if(Math.abs(kcal-rules.energy())>rules.energy()*.06||protein<.10||protein>.35||carb<.45||carb>.65||fat<.20||fat>.35
                ||Math.abs(protein+carb+fat-1)>.10)throw refuse("COVERAGE");
    }
}
