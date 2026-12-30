package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Rule;
import java.util.*;

/** Compare layouts of the same work. Ranking costs are preferences, never dose or safety thresholds. */
final class WeekComposition {
    private final Context context;
    private final Rule rule;
    private final Map<Long,Candidate> pool;
    private final PrescriptionValidator validator;
    private final SessionDurationCalculator duration;
    private final Map<java.time.DayOfWeek,Integer> slots;
    private final int target;
    private final Map<Block,Focus> cache = new HashMap<>();

    WeekComposition(Context context, Rule rule, Map<Long,Candidate> pool, PrescriptionValidator validator,
                    SessionDurationCalculator duration, int target) {
        this.context=context;
        this.rule=rule;
        this.pool=pool;
        this.validator=validator;
        this.duration=duration;
        this.slots=PrescriptionValidator.availability(context);
        this.target=target;
    }

    static char family(ExerciseMetadata m) {
        if (TrainingQuality.press(m.patterns())) return 'P';
        if (m.patterns().contains(Pattern.VERTICAL_PULL)||m.patterns().contains(Pattern.HORIZONTAL_PULL)) return 'R';
        if (!Collections.disjoint(m.patterns(),Set.of(Pattern.SQUAT,Pattern.HINGE,Pattern.LUNGE))) return 'L';
        var groups=new HashSet<Character>();
        for (Muscle muscle:m.primaryMuscles()) groups.add(switch(muscle){
            case BICEPS,FOREARMS,LATISSIMUS_DORSI,RHOMBOIDS,TRAPEZIUS -> 'R';
            case PECTORALS,TRICEPS -> 'P';
            case DELTOIDS,ROTATOR_CUFF -> 'U';
            case GLUTEALS,QUADRICEPS,HAMSTRINGS,ADDUCTORS,CALVES,HIP_FLEXORS,TIBIALIS_ANTERIOR -> 'L';
            default -> 'X';
        });
        return groups.size()==1 ? groups.iterator().next() : 'X';
    }

    static String label(Set<Character> f){
        boolean legs=f.contains('L'),push=f.contains('P'),pull=f.contains('R');
        if(legs && push && pull)return "Full Body";
        if(legs && (push||pull||f.contains('U')))return "Misto";
        if(legs)return "Lower";
        if(push&&pull)return "Upper";
        if(push)return "Push";
        if(pull)return "Pull";
        return f.contains('U')?"Upper":"Funcional";
    }

    private record Focus(char family,int tier,int priority,Set<Muscle> direct,Set<Muscle> support,Set<Equipment> kit){}
    private Focus focus(Block b) {
        return cache.computeIfAbsent(b,block->{
            var direct=EnumSet.noneOf(Muscle.class);
            var support=EnumSet.noneOf(Muscle.class);
            var kit=EnumSet.noneOf(Equipment.class);
            int tier=2,priority=0;
            for(var item:block.items()){
                var dose=item.dose();
                var m=pool.get(dose.exerciseId()).metadata();
                direct.addAll(m.primaryMuscles()); support.addAll(m.secondaryMuscles()); kit.addAll(m.equipment());
                boolean compound=m.articulation()==Articulation.MULTI_JOINT;
                boolean complex=m.difficulty()==Level.HIGH || m.motorControlDemand()==Level.HIGH
                        || m.primaryMuscles().contains(Muscle.ERECTOR_SPINAE) || m.secondaryMuscles().contains(Muscle.ERECTOR_SPINAE);
                tier=Math.min(tier,compound ? (complex?0:1) : 2);
                priority=Math.max(priority,(context.preferredIds().contains(dose.exerciseId())?6:0)
                        +(dose.percent1rm()==null?0:dose.percent1rm()/10)+m.stabilityDemand().ordinal());
            }
            support.removeAll(direct);
            return new Focus(family(pool.get(block.items().getFirst().dose().exerciseId()).metadata()),
                    block.purpose()==Purpose.CORE?3:block.purpose()==Purpose.WORK?tier:-1,priority,direct,support,kit);
        });
    }

    private int transition(Focus a,Focus b){
        if(a==null)return 0;
        int cost=a.family==b.family?0:(a.family=='L'||b.family=='L'?9:3);
        if(!a.kit.equals(b.kit)) cost+=Collections.disjoint(a.kit,b.kit)?3:1;
        if(!Collections.disjoint(a.direct,b.direct))cost+=5;
        if(!Collections.disjoint(a.support,b.direct))cost+=3;
        return cost;
    }

    Session order(Session day) {
        var pending=new ArrayList<>(day.blocks());
        var ordered=new ArrayList<Block>();
        var loaded=EnumSet.noneOf(Muscle.class);
        while(!pending.isEmpty()){
            var previous=ordered.isEmpty()?null:focus(ordered.getLast());
            var best=pending.stream().min(Comparator.comparingInt((Block b)->focus(b).tier)
                    .thenComparingInt(b->transition(previous,focus(b))-focus(b).priority
                            +(Collections.disjoint(loaded,focus(b).support)?0:3))
                    .thenComparingLong(b->b.items().getFirst().dose().exerciseId())).orElseThrow();
            ordered.add(best); pending.remove(best); loaded.addAll(focus(best).direct);
        }
        return new Session(day.day(),List.copyOf(ordered),day.preparation());
    }

    int prepared(Session day){
        if(context.mainBlockDuration())return duration.mainSeconds(day,pool);
        int raw=duration.calculate(day,pool).totalSeconds();
        int extra=SessionDurationCalculator.approach(context,day,pool,raw).stream()
                .mapToInt(SessionDurationCalculator.Ramp::seconds).sum();
        return SessionDurationCalculator.preparedSeconds(context,day,raw+extra,slots.get(day.day())*60);
    }

    private record Layout(int cost,int onTarget,int overlap){}
    private Layout evaluate(List<Session> week){
        int cost=0,hit=0,overlap=0;
        var daily=new ArrayList<Set<Character>>();
        for(var day:week){
            int raw=duration.calculate(day,pool).totalSeconds();
            int max=slots.get(day.day())*60;
            if((context.mainBlockDuration()?duration.mainSeconds(day,pool):raw)>max)return null;
            int used=prepared(day);
            int gap=Math.max(0,target-used*100/max);
            if(gap==0)hit++;
            cost+=gap*gap/3;
            var families=new HashSet<Character>();
            Focus prev=null;
            var seen=new HashSet<Long>();
            for(var b:day.blocks()){
                if(b.purpose()!=Purpose.WORK) continue;
                for(var i:b.items()){
                    long id=i.dose().exerciseId();
                    if(!rule.paired() && seen.stream().anyMatch(old->WeeklyPrescriptionPlanner.redundant(pool.get(old),pool.get(id))))return null;
                    if(!seen.add(id))return null;
                }
                var f=focus(b);
                families.add(f.family);
                cost+=transition(prev,f); prev=f;
            }
            if(families.isEmpty())return null;
            daily.add(families);
        }
        // Match actual work to full-body, upper/lower, PPL or a hybrid. No forced weekday template.
        int full=0,ul=0,ppl=0,hybrid=0;
        for(var f:daily){
            boolean lower=f.contains('L');
            boolean upper=f.contains('P')||f.contains('R')||f.contains('U');
            int missing=(lower?0:1)+(f.contains('P')?0:1)+(f.contains('R')?0:1);
            full+=missing*10;
            ul+=(lower&&upper?22:0)+(upper&&(!f.contains('P')||!f.contains('R'))?6:0);
            ppl+=(lower&&upper?22:0)+(f.contains('P')&&f.contains('R')?12:0);
            hybrid+=lower&&upper?missing*10:0;
        }
        cost+=Math.min(Math.min(full,ul),Math.min(ppl,hybrid+week.size()*3));
        for(var a:week)for(var b:week)if(a.day().plus(1)==b.day()){
            for(var first:a.blocks())for(var second:b.blocks()){
                if(first.purpose()!=Purpose.WORK||second.purpose()!=Purpose.WORK)continue;
                var x=focus(first);var y=focus(second);
                if(!Collections.disjoint(x.direct,y.support)||!Collections.disjoint(x.support,y.direct))overlap+=4;
                if(!Collections.disjoint(x.support,y.support))overlap++;
                // Sustained trunk support under load can occur on a pull day and on a lower day.
                if (x.support.contains(Muscle.ERECTOR_SPINAE) && y.support.contains(Muscle.ERECTOR_SPINAE)
                        && loaded(first) && loaded(second)) overlap+=10;
            }
        }
        return new Layout(cost+overlap*(context.recovery()==Recovery.REDUCED?10:5),hit,overlap);
    }

    private static boolean loaded(Block block) {
        return block.items().stream().map(Item::dose)
                .anyMatch(d -> d.percent1rm()!=null && d.percent1rm()>=70 && d.sets()>=2);
    }

    boolean ordered(Session session){
        return session.blocks().equals(order(session).blocks());
    }

    Plan optimize(Plan seed){
        var days=seed.sessions().stream().map(this::order).toList();
        var result=new Plan(seed.protocolVersion(),seed.policyVersion(),days);
        if(!validator.validate(context,result,rule,pool).isEmpty())return result;
        var score=evaluate(days);
        if(score==null)return result;
        // A block is indivisible, including OPT 2 and 5 pairs. Only accept strictly better feasible weeks.
        for(int pass=0;pass<days.size();pass++){
            var start=result.sessions();
            var before=result;
            for(int i=0;i<start.size();i++)for(int j=0;j<start.size();j++){
                if(i==j)continue;
                var a=start.get(i);var b=start.get(j);
                if(i<j){
                    var swapped=new ArrayList<>(start);
                    swapped.set(i,new Session(a.day(),b.blocks()));
                    swapped.set(j,new Session(b.day(),a.blocks()));
                    var swapScore=evaluate(swapped);
                    if(swapScore!=null && swapScore.onTarget>=score.onTarget && swapScore.overlap<=score.overlap
                            && swapScore.cost<score.cost){
                        var plan=new Plan(seed.protocolVersion(),seed.policyVersion(),List.copyOf(swapped));
                        if(validator.validate(context,plan,rule,pool).isEmpty()){
                            result=plan;
                            score=swapScore;
                        }
                    }
                }
                for(var move:a.blocks()){
                    if(move.purpose()!=Purpose.WORK)continue;
                    for(int k=-1;k<b.blocks().size();k++){
                        if(k>=0 && (i>j || b.blocks().get(k).purpose()!=Purpose.WORK))continue;
                        var left=new ArrayList<>(a.blocks());var right=new ArrayList<>(b.blocks());
                        left.remove(move);
                        if(k>=0)left.add(right.remove(k));
                        right.add(move);
                        if(left.isEmpty()||right.size()>30)continue;
                        var trial=new ArrayList<>(start);
                        trial.set(i,order(new Session(a.day(),left)));
                        trial.set(j,order(new Session(b.day(),right)));
                        var candidate=evaluate(trial);
                        if(candidate==null||candidate.onTarget<score.onTarget||candidate.overlap>score.overlap||candidate.cost>=score.cost)continue;
                        var plan=new Plan(seed.protocolVersion(),seed.policyVersion(),List.copyOf(trial));
                        if(!validator.validate(context,plan,rule,pool).isEmpty())continue;
                        result=plan;score=candidate;
                    }
                }
            }
            if(before==result)break;
        }
        return polish(result,score);
    }

    // Only exchange whole blocks within the chosen split. Preserve the weekly dose,
    // pairing, transition cost and recovery. Compare actual seconds, not rounded percentages.
    private Plan polish(Plan plan, Layout score){
        var days=plan.sessions();
        for(int i=0;i<days.size();i++){
            var a=days.get(i);
            if(deficit(a)==0)continue;
            Plan best=plan;
            long gain=0;
            for(int j=0;j<days.size();j++){
                if(i==j)continue;
                var b=days.get(j);
                for(var x:a.blocks())for(var y:b.blocks()){
                    if(x.purpose()!=y.purpose() || x.equals(y) || focus(x).family!=focus(y).family)continue;
                    if(x.purpose()!=Purpose.WORK && x.purpose()!=Purpose.CORE)continue;
                    var left=exchange(a,x,y);
                    var right=exchange(b,y,x);
                    long improvement=deficit(a)+deficit(b)-deficit(left)-deficit(right);
                    if(improvement<=gain || deficit(left)>=deficit(a))continue;
                    var trial=new ArrayList<>(days);
                    trial.set(i,left);
                    trial.set(j,right);
                    var next=evaluate(trial);
                    if(next==null || next.overlap>score.overlap || next.onTarget<score.onTarget || next.cost>score.cost)continue;
                    var candidate=new Plan(plan.protocolVersion(),plan.policyVersion(),List.copyOf(trial));
                    if(!validator.validate(context,candidate,rule,pool).isEmpty())continue;
                    gain=improvement;
                    best=candidate;
                }
            }
            if(best!=plan){
                plan=best;
                days=plan.sessions();
                score=evaluate(days);
            }
        }
        return plan;
    }

    private Session exchange(Session day, Block old, Block replacement){
        var blocks=new ArrayList<>(day.blocks());
        blocks.set(blocks.indexOf(old),replacement);
        return order(new Session(day.day(),blocks));
    }

    private long deficit(Session day){
        int max=slots.get(day.day())*60;
        long gap=Math.max(0,max*target/100-prepared(day));
        return gap*gap;
    }
}
