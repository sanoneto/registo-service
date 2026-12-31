package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import com.aneto.registo_horas_service.planos.service.ExerciseRanker.Ranked;
import com.aneto.registo_horas_service.planos.service.PrescriptionPolicy.Limits;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.util.*;

@Service
@RequiredArgsConstructor
public class WeeklyPrescriptionPlanner {
    record Draft(Plan plan, List<Selection> selection, List<String> issues) {}

    private final ExerciseRanker ranker;
    private final SessionDurationCalculator duration;
    private final MuscleVolumeCalculator volume;
    private final PrescriptionValidator validator;
    private final PrescriptionPolicy policy;
    private static final int CORE_SEARCH_RESERVE_MINUTES = 5;
    private int targetPercent=95;
    @org.springframework.beans.factory.annotation.Value("${training.prescription.target-percent:95}")
    void setTargetPercent(int percent){targetPercent=Math.clamp(percent,1,100);}

    Draft plan(Context context, Rule rule, Map<Long, Candidate> catalogue) {
        Draft draft=selectWeek(context,rule,catalogue);
        if(draft.plan()==null)return draft;
        var layout=new WeekComposition(context,rule,catalogue,validator,duration,targetPercent);
        var plan=layout.optimize(draft.plan());
        if (TrainingQuality.v1Profile(context) && context.recovery()==Recovery.NORMAL
                && context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())) {
            var varied=alternateAssistance(context,rule,plan,catalogue);
            if(validator.validateGenerated(context,varied,rule,catalogue).isEmpty()) plan=varied;
        }
        var selections=new ArrayList<Selection>();
        for(var day:plan.sessions())for(var block:day.blocks())for(var item:block.items()){
            draft.selection().stream().filter(entry->entry.exerciseId()==item.dose().exerciseId()).findFirst()
                    .ifPresent(entry->selections.add(new Selection(day.day(),entry.exerciseId(),entry.catalogRevision(),
                            entry.name(),entry.score(),entry.factors())));
        }
        return new Draft(plan,List.copyOf(selections),draft.issues());
    }

    // When repeated lifts share a synergist near its weekly cap, alternate the
    // main stimulus. Keep the exercise, OPT minimums and intentional priorities.
    private Plan alternateAssistance(Context ctx,Rule rule,Plan plan,Map<Long,Candidate> pool){
        var totals=volume.calculate(plan.sessions(),pool);
        var limits=policy.limits(ctx,rule);
        var minimum=rule.sequence().getFirst();
        var repeated=new HashSet<Long>();
        var seen=new HashSet<Long>();
        for(var day:plan.sessions()) for(var block:day.blocks()) if(block.purpose()==Purpose.WORK)
            for(var item:block.items()) if(!seen.add(item.dose().exerciseId())) repeated.add(item.dose().exerciseId());
        var reduced=new HashSet<Long>();
        var days=new ArrayList<Session>();
        for(var day:plan.sessions()){
            var blocks=new ArrayList<>(day.blocks());
            var shared=EnumSet.noneOf(Muscle.class);
            // Alternate priority without changing performance order.
            for(int i=0;i<blocks.size();i++){
                int pos=days.size()%2==0?i:blocks.size()-1-i;
                var block=blocks.get(pos);
                if(block.purpose()!=Purpose.WORK || block.items().size()!=1)continue;
                var item=block.items().getFirst();
                var d=item.dose();
                long id=d.exerciseId();
                var secondary=pool.get(id).metadata().secondaryMuscles();
                boolean overlap=secondary.stream().anyMatch(m->shared.contains(m) && totals.containsKey(m)
                    && totals.get(m).byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0)).indirect()>=limits.directSets());
                shared.addAll(secondary);
                if(!overlap || !repeated.contains(id) || reduced.contains(id) || ctx.preferredIds().contains(id)
                        || Boolean.TRUE.equals(ctx.latestTolerated().get(id)) || d.sets()<=minimum.sets().min()) continue;
                reduced.add(id);
                var light=new OptPhasePolicy.ExerciseDose(id,d.catalogRevision(),d.role(),d.sets()-1,
                    d.reps(),d.tempo(),d.percent1rm(),d.lowLoadHighVelocityObserved());
                blocks.set(pos,new Block(block.purpose(),List.of(new Item(light,item.holdSeconds())),
                    block.restBetweenExercisesSeconds(),block.restAfterRoundSeconds()));
            }
            days.add(new Session(day.day(),List.copyOf(blocks),day.preparation()));
        }
        return new Plan(plan.protocolVersion(),plan.policyVersion(),List.copyOf(days));
    }

    // Hybrid DEV only. Preserve an admissible incumbent before exploring alternatives.
    Draft hybridPlan(Context ctx, Rule rule, Map<Long,Candidate> pool, Plan incumbent) {
        if (incumbent != null && complete(ctx,rule,pool,incumbent))
            return describe(ctx,pool,incumbent);
        var original = plan(ctx,rule,pool);
        if (original.plan() != null && complete(ctx,rule,pool,original.plan())) return original;
        if (ctx.weeklyGroups() != null) return original.plan() == null ? original : insufficient("WEEKLY_FOCUS_INCOMPATIBLE");
        return new CoverageSearch(ctx,rule,pool).solve(original);
    }

    private boolean complete(Context ctx, Rule rule, Map<Long,Candidate> pool, Plan proposal) {
        if (!validator.validateGenerated(ctx,proposal,rule,pool).isEmpty()) return false;
        if (!TrainingQuality.assessPlan(proposal,pool).gaps().isEmpty()) return false;
        return proposal.sessions().stream().flatMap(s -> s.blocks().stream()).filter(b -> b.purpose()==Purpose.WORK)
                .flatMap(b -> b.items().stream()).anyMatch(i -> pool.get(i.dose().exerciseId()).metadata().goals().contains(ctx.readiness().goal()));
    }

    // Optimistic upper bound for generated single-exercise hypertrophy blocks only.
    // Charge each lift to one prime mover. Ignoring indirect load can only raise this bound.
    OptionalInt weeklyCeiling(Context ctx, Rule rule, Map<Long,Candidate> pool) {
        if (!TrainingQuality.v1Profile(ctx) || rule.paired()) return OptionalInt.empty();
        var dose=rule.sequence().getFirst();
        if (dose.tempo()!=Tempo.CONTROLLED_202) return OptionalInt.empty();
        var coverage=new EnumMap<Muscle,Integer>(Muscle.class);
        var lifts=pool.values().stream().filter(c->!TrainingQuality.core(c.id(),c.metadata())).toList();
        for(var lift:lifts) for(var m:lift.metadata().primaryMuscles()) coverage.merge(m,1,Integer::sum);
        var seconds=new EnumMap<Muscle,Integer>(Muscle.class);
        for(var lift:lifts) {
            var meta=lift.metadata();
            if(meta.primaryMuscles().isEmpty() || PrescriptionValidator.isIsometric(lift))
                return OptionalInt.empty();
            var primary=meta.primaryMuscles().stream().max(Comparator.<Muscle>comparingInt(coverage::get)
                    .thenComparing(Muscle::name)).orElseThrow();
            int repTime=dose.reps().max()*4;
            if(meta.laterality()!=Laterality.BILATERAL)repTime=2*repTime+SessionDurationCalculator.CHANGE_SIDE_SECONDS;
            int transition=Math.ceilDiv(SessionDurationCalculator.CHANGE_BLOCK_SECONDS,dose.sets().min());
            seconds.merge(primary,repTime+rule.restAfterBlockSeconds().max()+transition,Math::max);
        }
        return OptionalInt.of(policy.limits(ctx,rule).directSets()*seconds.values().stream().mapToInt(Integer::intValue).sum());
    }

    // Expand only a validated week within clinical limits.
    Draft fitMain(Context ctx, Rule rule, Map<Long,Candidate> pool, Draft seed) {
        if (!ctx.mainBlockDuration() || !seed.issues().isEmpty() || !TrainingQuality.v1Profile(ctx)
                || ctx.recovery()!=Recovery.NORMAL || !ctx.highEffortIds().isEmpty()) return seed;
        var week=new ArrayList<>(seed.plan().sessions());
        var limits=policy.limits(ctx,rule);
        var slots=PrescriptionValidator.availability(ctx);
        var layout=new WeekComposition(ctx,rule,pool,validator,duration,targetPercent);
        for(int i=0;i<week.size();i++) {
            var day=week.get(i);
            int budget=slots.get(day.day())*60;
            var groups=ctx.weeklyGroups()==null ? List.<String>of() : ctx.weeklyGroups().get(i);
            var choices=pool.values().stream()
                    .filter(c -> !TrainingQuality.core(c.id(),c.metadata()) && !spinalDemand(c)
                            && !Boolean.FALSE.equals(ctx.latestTolerated().get(c.id()))
                            && c.metadata().goals().contains(ctx.readiness().goal())
                            && (groups.isEmpty() || WeeklyFocus.priority(groups,c)>0))
                    .map(c -> ranker.rank(c,ctx,Set.of(),Map.of()))
                    .sorted(Comparator.comparingInt(Ranked::score).reversed().thenComparingLong(r->r.candidate().id())).toList();
            for(var rank:choices){
                var current=week.get(i);
                if(current.blocks().size()>=30 || duration.mainSeconds(current,pool)>=budget*targetPercent/100)break;
                if(current.blocks().stream().flatMap(b->b.items().stream())
                        .anyMatch(item->redundant(rank.candidate(),pool.get(item.dose().exerciseId()))))continue;
                var trial=new Session(day.day(),new ArrayList<>(current.blocks()),day.preparation());
                week.set(i,trial);
                if(tryBlock(ctx,List.of(rank),rule,week,trial,budget/60,pool,limits,false)){
                    week.set(i,layout.order(trial));
                    if(validChange(ctx,rule,pool,seed.plan(),week))continue;
                }
                week.set(i,current);
            }
            // One additional set at most per low-demand movement, only within the protocol and weekly caps.
            for(int j=0;j<week.get(i).blocks().size();j++){
                var current=week.get(i);
                if(duration.mainSeconds(current,pool)>=budget*targetPercent/100)break;
                var b=current.blocks().get(j);
                if(b.purpose()!=Purpose.WORK || b.items().size()!=1)continue;
                var item=b.items().getFirst();
                var d=item.dose();
                var c=pool.get(d.exerciseId());
                if(spinalDemand(c) || extraRisk(ctx,c) || d.sets()>=rule.sequence().getFirst().sets().max()
                        || d.percent1rm()==null || d.percent1rm()>75 || item.holdSeconds()>0)continue;
                var dose=new OptPhasePolicy.ExerciseDose(d.exerciseId(),d.catalogRevision(),d.role(),d.sets()+1,
                        d.reps(),d.tempo(),d.percent1rm(),d.lowLoadHighVelocityObserved());
                var blocks=new ArrayList<>(current.blocks());
                blocks.set(j,new Block(Purpose.WORK,List.of(new Item(dose,0)),0,b.restAfterRoundSeconds()));
                week.set(i,new Session(day.day(),blocks,day.preparation()));
                if(!validChange(ctx,rule,pool,seed.plan(),week))week.set(i,current);
            }
            var current=week.get(i);
            var blocks=new ArrayList<>(current.blocks());
            int gap=budget-duration.mainSeconds(current,pool);
            int last=-1;
            for(int j=0;j<blocks.size();j++)if(blocks.get(j).purpose()==Purpose.WORK)last=j;
            int[] pauses=new int[blocks.size()], room=new int[blocks.size()];
            for(int j=0;j<=last;j++){
                var block=blocks.get(j);
                if(block.purpose()!=Purpose.WORK)continue;
                pauses[j]=block.items().getFirst().dose().sets()-(j==last?1:0);
                room[j]=Math.max(0,rule.restAfterBlockSeconds().max()-block.restAfterRoundSeconds());
            }
            int[] increases=restAllocation(gap,pauses,room);
            for(int j=0;j<=last;j++){
                if(increases[j]==0)continue;
                var block=blocks.get(j);
                blocks.set(j,new Block(Purpose.WORK,block.items(),block.restBetweenExercisesSeconds(),
                        block.restAfterRoundSeconds()+increases[j]));
            }
            week.set(i,new Session(day.day(),List.copyOf(blocks),day.preparation()));
            if(!validChange(ctx,rule,pool,seed.plan(),week))week.set(i,current);
        }
        return describe(ctx,pool,new Plan(seed.plan().protocolVersion(),seed.plan().policyVersion(),List.copyOf(week)));
    }

    // Each second added to one block applies to every pause in that block.
    // Find the closest reachable time below the target without changing work or shortening rest.
    static int[] restAllocation(int gap,int[] pauses,int[] room) {
        int[] increases=new int[room.length];
        if(gap<=0)return increases;
        int maximum=0;
        for(int i=0;i<room.length;i++)if(pauses[i]>0){
            maximum+=pauses[i]*room[i];
            increases[i]=room[i];
        }
        if(maximum<=gap)return increases;
        Arrays.fill(increases,0);
        int[] via=new int[gap+1];
        Arrays.fill(via,-1);
        via[0]=0;
        int best=0;
        for(int i=0;i<room.length && best<gap;i++){
            int step=pauses[i];
            if(step<=0)continue;
            for(int k=0;k<room[i] && best<gap;k++){
                for(int time=Math.min(gap,best+step);time>=step;time--){
                    if(via[time]<0 && via[time-step]>=0){
                        via[time]=i;
                        best=Math.max(best,time);
                    }
                }
            }
        }
        while(best>0){
            int index=via[best];
            increases[index]++;
            best-=pauses[index];
        }
        return increases;
    }

    // Try already selected variants that spare a saturated synergist. The original catalogue
    // remains authoritative for validation. Never discard an explicit preference or history.
    Draft distributeMain(Context ctx,Rule rule,Map<Long,Candidate> pool,Draft seed) {
        var baseline=fitMain(ctx,rule,pool,seed);
        if(ctx.weeklyGroups()==null || !ctx.mainBlockDuration() || !TrainingQuality.v1Profile(ctx)
                || ctx.recovery()!=Recovery.NORMAL || !ctx.highEffortIds().isEmpty()
                || !ctx.declaredConditions().isEmpty() || !baseline.issues().isEmpty()
                || FitnessScope.active() || !ctx.preferredIds().isEmpty() || !ctx.latestTolerated().isEmpty()
                || pool.values().stream().anyMatch(c->TechnicalCatalogue.inferred(c.revision())))return baseline;
        var slots=PrescriptionValidator.availability(ctx);
        long loss=shortfall(ctx,baseline,pool,slots);
        if(loss==0)return baseline;
        int cap=policy.limits(ctx,rule).totalSets();
        var saturated=EnumSet.noneOf(Muscle.class);
        volume.calculate(baseline.plan().sessions(),pool).forEach((m,v)->{
            var work=v.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0));
            var core=v.byPurpose().getOrDefault(Purpose.CORE,new Counts(0,0));
            if(work.indirect()>0 && work.direct()+work.indirect()+core.direct()+core.indirect()>=cap)saturated.add(m);
        });
        if(saturated.isEmpty())return baseline;
        var best=baseline;
        var variants=baseline.plan().sessions().stream().flatMap(s->s.blocks().stream())
                .filter(b->b.purpose()==Purpose.WORK).flatMap(b->b.items().stream())
                .map(item->item.dose().exerciseId()).distinct().sorted().map(pool::get)
                .filter(c->Collections.disjoint(c.metadata().secondaryMuscles(),saturated)).toList();
        var tried=new HashSet<Set<Long>>();
        for(var variant:variants){
            var omit=pool.values().stream().filter(c->redundant(variant,c)
                    && !Collections.disjoint(c.metadata().secondaryMuscles(),saturated))
                    .map(Candidate::id).collect(java.util.stream.Collectors.toSet());
            if(omit.isEmpty() || !tried.add(omit))continue;
            var subset=new TreeMap<>(pool);
            subset.keySet().removeAll(omit);
            var alternative=plan(ctx,rule,subset);
            if(alternative.plan()==null || !alternative.issues().isEmpty())continue;
            var trial=fitMain(ctx,rule,pool,alternative);
            if(!validChange(ctx,rule,pool,baseline.plan(),trial.plan().sessions()))continue;
            var current=best.plan().sessions().stream().mapToInt(s->duration.mainSeconds(s,pool)).summaryStatistics();
            var next=trial.plan().sessions().stream().mapToInt(s->duration.mainSeconds(s,pool)).summaryStatistics();
            long candidateLoss=shortfall(ctx,trial,pool,slots);
            if(next.getMin()>=current.getMin() && next.getSum()>current.getSum() && candidateLoss<loss){
                best=trial;
                loss=candidateLoss;
            }
        }
        return best;
    }

    // A single optional proposal, never added to the prescribed plan or its recorded times.
    record Complement(int day, Candidate exercise, Block block, int seconds, Plan preview) {}

    Optional<Complement> complement(Context ctx,Rule rule,Map<Long,Candidate> pool,Plan original){
        if(!ctx.mainBlockDuration() || !TrainingQuality.v1Profile(ctx) || ctx.recovery()!=Recovery.NORMAL
                || !ctx.highEffortIds().isEmpty() || !ctx.declaredConditions().isEmpty()
                || rule.paired() || !validator.validate(ctx,original,rule,pool).isEmpty())return Optional.empty();
        var slots=PrescriptionValidator.availability(ctx);
        var limits=policy.limits(ctx,rule);
        var layout=new WeekComposition(ctx,rule,pool,validator,duration,targetPercent);
        var candidates=pool.values().stream()
                .filter(c->!TechnicalCatalogue.inferred(c.revision()) && !TrainingQuality.core(c.id(),c.metadata())
                        && !HybridTrainingPolicy.cardio(c) && !spinalDemand(c) && !extraRisk(ctx,c)
                        && !PrescriptionValidator.isIsometric(c) && c.metadata().goals().contains(ctx.readiness().goal()))
                .map(c->ranker.rank(c,ctx,Set.of(),Map.of()))
                .sorted(Comparator.comparingInt(Ranked::score).reversed().thenComparingLong(r->r.candidate().id())).toList();
        var order=new ArrayList<>(original.sessions());
        order.sort(Comparator.comparingInt(s->duration.mainSeconds(s,pool)-slots.get(s.day())*60));
        for(var day:order){
            int index=original.sessions().indexOf(day);
            int minutes=slots.get(day.day());
            int before=duration.mainSeconds(day,pool);
            if(before>=minutes*60 || day.blocks().size()>=30)continue;
            for(var rank:candidates){
                var c=rank.candidate();
                if(ctx.weeklyGroups()!=null && WeeklyFocus.priority(ctx.weeklyGroups().get(index),c)==0)continue;
                if(day.blocks().stream().flatMap(b->b.items().stream())
                        .anyMatch(item->redundant(c,pool.get(item.dose().exerciseId()))))continue;
                var week=new ArrayList<>(original.sessions());
                var trial=new Session(day.day(),new ArrayList<>(day.blocks()),day.preparation());
                week.set(index,trial);
                if(!tryBlock(ctx,List.of(rank),rule,week,trial,minutes,pool,limits,true))continue;
                var block=trial.blocks().getLast();
                var ordered=layout.order(trial);
                week.set(index,ordered);
                if(!validChange(ctx,rule,pool,original,week))continue;
                var preview=new Plan(original.protocolVersion(),original.policyVersion(),List.copyOf(week));
                return Optional.of(new Complement(index+1,c,block,duration.mainSeconds(ordered,pool)-before,preview));
            }
        }
        return Optional.empty();
    }

    private boolean extraRisk(Context ctx,Candidate c){
        return Boolean.FALSE.equals(ctx.latestTolerated().get(c.id())) || c.metadata().stabilityDemand()==Level.HIGH
                || c.metadata().motorControlDemand()==Level.HIGH || TrainingQuality.extraReserve(ctx,c);
    }

    private boolean validChange(Context ctx,Rule rule,Map<Long,Candidate> pool,Plan seed,List<Session> week){
        var next=new Plan(seed.protocolVersion(),seed.policyVersion(),week);
        return validator.validateGenerated(ctx,next,rule,pool).isEmpty()
                && TrainingQuality.assessPlan(seed,pool).gaps().containsAll(TrainingQuality.assessPlan(next,pool).gaps());
    }

    private Draft describe(Context ctx, Map<Long,Candidate> pool, Plan plan) {
        var selected = new ArrayList<Selection>();
        var covered = EnumSet.noneOf(Pattern.class);
        var used = new EnumMap<Muscle,Integer>(Muscle.class);
        for (var session : plan.sessions()) for (var block : session.blocks()) for (var item : block.items()) {
            var c = pool.get(item.dose().exerciseId());
            var rank = ranker.rank(c,ctx,covered,used);
            selected.add(new Selection(session.day(),c.id(),c.revision(),c.name(),rank.score(),rank.factors()));
            covered.addAll(c.metadata().patterns());
            c.metadata().primaryMuscles().forEach(m -> used.merge(m,item.dose().sets(),Integer::sum));
        }
        return new Draft(plan,List.copyOf(selected),List.of());
    }

    private final class CoverageSearch {
        private record Choice(List<Ranked> exercises, Set<String> covers, int score) {}
        private final Context ctx;
        private final Rule rule;
        private final Map<Long,Candidate> pool;
        private final Limits limits;
        private final Map<DayOfWeek,Integer> slots;
        private final Map<String,List<Choice>> domains = new TreeMap<>();
        private int remaining = 2400;

        CoverageSearch(Context ctx, Rule rule, Map<Long,Candidate> pool) {
            this.ctx=ctx; this.rule=rule; this.pool=pool;
            limits=policy.limits(ctx,rule);
            slots=PrescriptionValidator.availability(ctx);
            TrainingQuality.coveragePatterns().forEach(p -> domains.put(p.name(),new ArrayList<>()));
            ctx.requiredPatterns().forEach(p -> domains.put(p.name(),new ArrayList<>()));
            domains.put("DIRECT_HAMSTRINGS",new ArrayList<>());
            domains.put("OBJECTIVE",new ArrayList<>());
        }

        private void add(List<Ranked> pair) {
            Set<String> keys = new TreeSet<>();
            for (var ranked : pair) {
                var m = ranked.candidate().metadata();
                for (var p:m.patterns()) if (domains.containsKey(p.name())) keys.add(p.name());
                if (m.primaryMuscles().contains(Muscle.HAMSTRINGS)) keys.add("DIRECT_HAMSTRINGS");
                if (m.goals().contains(ctx.readiness().goal())) keys.add("OBJECTIVE");
            }
            var choice = new Choice(pair,keys,pair.stream().mapToInt(Ranked::score).sum());
            keys.forEach(key -> domains.get(key).add(choice));
        }

        private Draft unresolved(Draft original, String issue) {
            return new Draft(original.plan(),original.selection(),List.of(issue));
        }

        Draft solve(Draft original) {
            if (rule.phase()==OptPhase.POWER && ctx.observedPowerVariants().isEmpty())
                return unresolved(original,"POWER_OBSERVATION_REQUIRED");
            if (pool.values().stream().noneMatch(c -> TrainingQuality.core(c.id(),c.metadata())))
                return unresolved(original,"INSUFFICIENT_ELIGIBLE_CORE");
            var work=pool.values().stream().filter(c -> !TrainingQuality.core(c.id(),c.metadata()))
                    .sorted(Comparator.comparingLong(Candidate::id)).map(c -> ranker.rank(c,ctx,Set.of(),Map.of())).toList();
            for (var first:work) {
                if ((rule.phase()==OptPhase.POWER || rule.phase()==OptPhase.MAXIMAL_STRENGTH)
                        && first.candidate().metadata().articulation()!=Articulation.MULTI_JOINT) continue;
                if (!rule.paired()) add(List.of(first));
                else for (var second:work) if (compatiblePair(first.candidate(),second.candidate(),rule,ctx))
                    add(List.of(first,second));
            }
            var absent=domains.keySet().stream().filter(k -> domains.get(k).isEmpty()).toList();
            if (!absent.isEmpty()) return unresolved(original,"INSUFFICIENT_ELIGIBLE_"+(rule.paired()?"PAIRS":"PATTERNS")+":"+String.join(",",absent));
            var days=new ArrayList<>(slots.keySet());
            int min=Integer.valueOf(1).equals(ctx.preferredFrequency())?rule.weeklyFrequency().min():Math.max(2,rule.weeklyFrequency().min());
            int max=Math.min(ctx.requestedDays(),Math.min(rule.weeklyFrequency().max(),limits.systemicDays()));
            var calendars=new ArrayList<List<DayOfWeek>>();
            for(int mask=1;mask<(1<<days.size());mask++){
                if(Integer.bitCount(mask)<min || Integer.bitCount(mask)>max)continue;
                var week=new ArrayList<DayOfWeek>();
                for(int i=0;i<days.size();i++)if((mask&(1<<i))!=0)week.add(days.get(i));
                calendars.add(week);
            }
            calendars.sort(Comparator.<List<DayOfWeek>>comparingInt(List::size).reversed()
                    .thenComparing(Comparator.comparingInt(TrainingQuality::minimumGap).reversed()));
            for(var calendar:calendars) {
                var sessions=calendar.stream().map(day -> new Session(day,new ArrayList<>())).toList();
                var result=visit(sessions,new TreeSet<>(domains.keySet()));
                if(result!=null)return describe(ctx,pool,result);
                if(remaining<=0)break;
            }
            return unresolved(original,remaining<=0?"COVERAGE_SEARCH_LIMIT":"COVERAGE_CONSTRAINT_CONFLICT");
        }

        private Plan visit(List<Session> sessions, Set<String> missing) {
            if(missing.isEmpty()){
                if(sessions.stream().anyMatch(d -> d.blocks().isEmpty()))return null;
                var copy=sessions.stream().map(d -> new Session(d.day(),new ArrayList<>(d.blocks()))).toList();
                TrainingQuality.addCore(ctx,rule,pool,copy,new ArrayList<>(),slots,limits,duration,validator);
                var layout=new WeekComposition(ctx,rule,pool,validator,duration,targetPercent);
                var plan=new Plan(rule.version(),policy.version,copy.stream().map(layout::order).toList());
                return complete(ctx,rule,pool,plan)?plan:null;
            }
            var key=missing.stream().min(Comparator.comparingInt(k -> domains.get(k).size())).orElseThrow();
            var options=domains.get(key).stream().sorted(Comparator
                    .comparingLong((Choice c)->c.covers().stream().filter(missing::contains).count()).reversed()
                    .thenComparing(Comparator.comparingInt(Choice::score).reversed())).toList();
            var days=sessions.stream().sorted(Comparator.comparingDouble(d ->
                    (double)duration.calculate(d,pool).totalSeconds()/slots.get(d.day()))).toList();
            for(var option:options)for(var day:days){
                if(--remaining<0)return null;
                if(day.blocks().stream().flatMap(b->b.items().stream()).anyMatch(i -> option.exercises().stream()
                        .anyMatch(r->r.candidate().id()==i.dose().exerciseId())))continue;
                if(!tryBlock(ctx,option.exercises(),rule,sessions,day,slots.get(day.day()),pool,limits,false))continue;
                var rest=new TreeSet<>(missing);rest.removeAll(option.covers());
                var solution=visit(sessions,rest);
                day.blocks().removeLast();
                if(solution!=null)return solution;
            }
            return null;
        }
    }

    private Draft selectWeek(Context context, Rule rule, Map<Long,Candidate> catalogue) {
        if (context.weeklyGroups() != null) return buildWeek(context, rule, catalogue);
        Draft draft = balancedPlan(context, rule, catalogue);
        // Compare a second allocation grouping overlapping inferred variants. Same individual
        // exclusions, dose, weekly limits and recovery checks in both searches.
        if (draft.plan()!=null && rule.phase()==OptPhase.MUSCULAR_DEVELOPMENT && context.recovery()==Recovery.NORMAL
                && catalogue.values().stream().anyMatch(c->TechnicalCatalogue.inferred(c.revision()))) {
            var slots=PrescriptionValidator.availability(context);
            long cost=shortfall(context,draft,catalogue,slots);
            if(cost>0){
                var reduced=new TreeMap<>(catalogue);
                var seen=new HashSet<String>();
                reduced.values().removeIf(c->TechnicalCatalogue.inferred(c.revision()) && !context.preferredIds().contains(c.id())
                        && !context.latestTolerated().containsKey(c.id()) && !seen.add(new TreeSet<>(c.metadata().primaryMuscles()).toString()
                            + new TreeSet<>(c.metadata().patterns())+new TreeSet<>(c.metadata().equipment())));
                if(reduced.size()<catalogue.size()){
                    var alternative=balancedPlan(context,rule,reduced);
                    if(alternative.plan()!=null && alternative.plan().sessions().size()==draft.plan().sessions().size()
                            && daysAtTarget(context,alternative,catalogue,slots)>=daysAtTarget(context,draft,catalogue,slots)
                            && shortfall(context,alternative,catalogue,slots)<cost
                            && splitCost(alternative.plan().sessions(),catalogue)<=splitCost(draft.plan().sessions(),catalogue)
                            && validator.validate(context,alternative.plan(),rule,catalogue).isEmpty()) draft=alternative;
                }
            }
        }
        if (draft.plan() == null || rule.phase() != OptPhase.MUSCULAR_DEVELOPMENT
                || rule.paired() || context.recovery() != Recovery.NORMAL) return draft;
        var week = new ArrayList<>(draft.plan().sessions());
        var selections = new ArrayList<>(draft.selection());
        var occupied = new HashSet<Long>();
        selections.forEach(s -> occupied.add(s.exerciseId()));
        var anchors = new HashSet<Long>();
        var limits = policy.limits(context, rule);
        // Keep the first exposure for progression. Only rotate subsequent single-exercise blocks.
        for (int i = 0; i < week.size(); i++) {
            var day = week.get(i);
            for (int j = 0; j < day.blocks().size(); j++) {
                var block = day.blocks().get(j);
                if (block.items().size() != 1 || (block.purpose()!=Purpose.WORK && block.purpose()!=Purpose.CORE)) continue;
                long id = block.items().getFirst().dose().exerciseId();
                if (anchors.add(id) || context.preferredIds().contains(id)) continue;
                var source = catalogue.get(id);
                boolean core = block.purpose()==Purpose.CORE;
                var alternatives = catalogue.values().stream()
                        .filter(c -> !occupied.contains(c.id()) && !context.highEffortIds().contains(c.id()))
                        .filter(c -> equivalent(source,c,core))
                        .map(c -> ranker.rank(c,context,Set.of(),Map.of()))
                        .sorted(Comparator.comparingInt(Ranked::score).reversed()
                                .thenComparingLong(r -> r.candidate().id())).toList();
                for (var alt : alternatives) {
                    var c = alt.candidate();
                    var blocks = new ArrayList<>(day.blocks());
                    blocks.remove(j);
                    var trialDay = new Session(day.day(),blocks,day.preparation());
                    var trial = new ArrayList<>(week);
                    trial.set(i,trialDay);
                    if (core) blocks.add(TrainingQuality.accessory(c,context,rule));
                    else {
                        var target = TrainingQuality.dose(context,rule,c,limits);
                        int sets = block.items().getFirst().dose().sets();
                        if (target.sets() < sets || !append(context, new TrainingQuality.Target(sets,target.repetitions(),
                                target.increase(),target.rest()),List.of(alt),rule,trial,trialDay,
                                PrescriptionValidator.availability(context).get(day.day()),catalogue,limits)) continue;
                    }
                    blocks.add(j,blocks.removeLast());
                    trial.set(i,new Session(day.day(),List.copyOf(blocks),day.preparation()));
                    var plan = new Plan(draft.plan().protocolVersion(),draft.plan().policyVersion(),List.copyOf(trial));
                    if (!validator.validate(context,plan,rule,catalogue).isEmpty()) continue;
                    var factors = new ArrayList<>(alt.factors());
                    factors.add(new Factor("ROTATION",0,"EQUIVALENT_AFTER_FIRST_EXPOSURE"));
                    var replacement = new Selection(day.day(),c.id(),c.revision(),c.name(),alt.score(),List.copyOf(factors));
                    var dayKey = day.day();
                    selections.replaceAll(s -> s.day()==dayKey && s.exerciseId()==id ? replacement : s);
                    occupied.add(c.id());
                    week = trial;
                    day = week.get(i);
                    draft = new Draft(plan,List.copyOf(selections),draft.issues());
                    break;
                }
            }
        }
        if (TrainingQuality.v1Profile(context) && !context.latestTolerated().isEmpty()) {
            // Rotation can move a minimum dose to a tolerated variant. Restore only its own target,
            // once per exercise, inside the original weekly and recovery limits.
            var adjusted = week.stream().map(s -> new Session(s.day(),new ArrayList<>(s.blocks()),s.preparation())).toList();
            restoreTargetSets(context,rule,adjusted,PrescriptionValidator.availability(context),catalogue,limits,true);
            var fixed = adjusted.stream().map(s -> new Session(s.day(),List.copyOf(s.blocks()),s.preparation())).toList();
            var plan = new Plan(draft.plan().protocolVersion(),draft.plan().policyVersion(),fixed);
            if (!fixed.equals(week) && validator.validate(context,plan,rule,catalogue).isEmpty())
                return new Draft(plan,draft.selection(),draft.issues());
        }
        return draft;
    }

    private static boolean equivalent(Candidate source, Candidate candidate, boolean core) {
        var a = source.metadata();
        var b = candidate.metadata();
        if (core != TrainingQuality.core(candidate.id(),b) || !a.primaryMuscles().equals(b.primaryMuscles())
                || b.motorControlDemand().ordinal()>a.motorControlDemand().ordinal()
                || b.stabilityDemand().ordinal()>a.stabilityDemand().ordinal()
                || b.impact().ordinal()>a.impact().ordinal()) return false;
        if (core) return a.patterns().containsAll(b.patterns());
        return a.patterns().equals(b.patterns()) && b.difficulty().ordinal() <= Math.max(Level.MODERATE.ordinal(),a.difficulty().ordinal())
                && a.articulation()==b.articulation() && a.laterality()==b.laterality()
                && a.contractions().equals(b.contractions());
    }

    private Draft balancedPlan(Context context, Rule rule, Map<Long, Candidate> catalogue) {
        var original = buildWeek(context, rule, catalogue);
        if (original.plan() == null || !TrainingQuality.v1Profile(context)
                || !context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())
                || direct(volume.calculate(original.plan().sessions(), catalogue), Muscle.HAMSTRINGS) > 0)
            return original;

        // A glute-only hinge can occupy the last slot of a short week.
        // Retry with dual-coverage hinges from the SAME individually eligible pool.
        var alternatives = new TreeMap<>(catalogue);
        alternatives.values().removeIf(c -> c.metadata().patterns().contains(Pattern.HINGE)
                && (!c.metadata().primaryMuscles().contains(Muscle.HAMSTRINGS)
                || context.highEffortIds().contains(c.id())
                || Boolean.FALSE.equals(context.latestTolerated().get(c.id()))));
        if (alternatives.size() == catalogue.size() || alternatives.values().stream()
                .noneMatch(c -> c.metadata().patterns().contains(Pattern.HINGE))) return original;
        var retry = buildWeek(context, rule, alternatives);
        if (retry.plan() == null || retry.plan().sessions().size() != original.plan().sessions().size()
                || !validator.validate(context, retry.plan(), rule, catalogue).isEmpty()) return original;
        var week = retry.plan().sessions();
        if (direct(volume.calculate(week, catalogue), Muscle.HAMSTRINGS) == 0) return original;
        if (original.plan().sessions().stream().flatMap(d -> d.blocks().stream()).anyMatch(b -> b.purpose()==Purpose.CORE)
                && week.stream().flatMap(d -> d.blocks().stream()).noneMatch(b -> b.purpose()==Purpose.CORE)) return original;
        return retry;
    }

    private Draft buildWeek(Context context, Rule rule, Map<Long, Candidate> catalogue) {
        if (rule.phase() == OptPhase.POWER && context.observedPowerVariants().isEmpty())
            return insufficient("POWER_OBSERVATION_REQUIRED");
        var limits = policy.limits(context, rule);
        var available = PrescriptionValidator.availability(context);
        if (context.requestedDays() > available.size()) return insufficient("INSUFFICIENT_AVAILABLE_DAYS");
        int requestedDays = Math.min(context.requestedDays(), Math.min(rule.weeklyFrequency().max(), limits.systemicDays()));
        // A single weekly session must be an explicit preference, never a silent fallback.
        int minimum = Integer.valueOf(1).equals(context.preferredFrequency()) ? rule.weeklyFrequency().min()
                : Math.max(2,rule.weeklyFrequency().min());
        if (requestedDays < minimum) return insufficient("INSUFFICIENT_AVAILABLE_DAYS");
        if (catalogue.values().stream().filter(c -> !TrainingQuality.core(c.id(), c.metadata())).count() < rule.sequence().size()) return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES");
        if (rule.sequence().stream().anyMatch(dose -> dose.percent1rm() != null
                && dose.percent1rm().min() > limits.maxPercent1rm())) return insufficient("PHASE_INTENSITY_INCOMPATIBLE_WITH_RECOVERY");

        if (context.weeklyGroups() != null) {
            if (!com.aneto.registo_horas_service.planos.modelos.WeeklyRules.validDays(context.weeklyGroups(), requestedDays)
                    || requestedDays != context.requestedDays()) return insufficient("WEEKLY_FREQUENCY_MISMATCH");
            minimum = requestedDays;
        }
        var dayChoices = new ArrayList<List<DayOfWeek>>();
        var days = new ArrayList<>(available.keySet());
        int masks = 1 << days.size();
        for (int count = requestedDays; count >= minimum; count--) {
            for (int mask = 1; mask < masks; mask++) {
                if (Integer.bitCount(mask) != count) continue;
                var selection = new ArrayList<DayOfWeek>();
                for (int i = 0; i < days.size(); i++) {
                    if ((mask & (1 << i)) != 0) selection.add(days.get(i));
                }
                dayChoices.add(selection);
            }
        }
        dayChoices.sort(Comparator.<List<DayOfWeek>>comparingInt(List::size).reversed()
                .thenComparing(Comparator.comparingInt(TrainingQuality::minimumGap).reversed())
                .thenComparing(Comparator.comparingInt((List<DayOfWeek> option) -> option.stream()
                        .mapToInt(available::get).sum()).reversed()));
        if (context.weeklyGroups() != null) {
            return personalizedWeek(context, rule, catalogue, limits, available, dayChoices);
        }
        if (TrainingQuality.v1Profile(context) && context.recovery() == Recovery.NORMAL
                && context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())) {
            var baseline = dayChoices.stream().filter(daysOption -> daysOption.size() <= 4).toList();
            var optimized = compareWeeks(baseline, available, context, rule, catalogue, limits);
            // Leave room for trunk work before filling the week with optional lifts.
            // Only the work search is shortened. Final validation uses the original time limits.
            if (!context.mainBlockDuration() && optimized == null && requestedDays == 2 && catalogue.values().stream()
                    .anyMatch(c -> TrainingQuality.core(c.id(), c.metadata()))) {
                var workBudget = new EnumMap<DayOfWeek, Integer>(DayOfWeek.class);
                available.forEach((day, minutes) -> workBudget.put(day, Math.max(1, minutes - CORE_SEARCH_RESERVE_MINUTES)));
                optimized = compareWeeks(baseline, workBudget, context, rule, catalogue, limits);
            }
            if (optimized != null && requestedDays<=4) return optimized;
            if (requestedDays>4) {
                var split = optimized == null ? null : redistribute(optimized,dayChoices,context,rule,catalogue,available,limits);
                // The short-week seed is a comparison, never a ceiling on calendar search.
                var full = compareWeeks(dayChoices.stream().filter(d -> d.size()==requestedDays).toList(),
                        available,context,rule,catalogue,limits);
                if (full != null && (split == null || betterCalendar(full,split,context,catalogue,limits,available))) return full;
                if (split != null) return split;
            }
        }
        Draft fallback = null;
        for (var choice : dayChoices) {
            var draft = construct(choice, available, context, rule, catalogue, limits, 0, false, false, false, false);
            if (draft.plan() == null) continue;
            if (fallback == null) fallback = draft;
            // Do not reserve a separate visit for one isolated movement if a spaced split covers more.
            if (rule.phase() != OptPhase.MUSCULAR_DEVELOPMENT || draft.plan().sessions().stream()
                    .allMatch(day -> day.blocks().stream().filter(b -> b.purpose() == Purpose.WORK).count() >= 2))
                return draft;
        }
        if (fallback != null) return fallback;
        // A high scoring repeat can take the last slot needed by an obligatory pattern.
        // Retry only failed OPT 3 weeks. Same dose, rest, safety and recovery checks.
        if (TrainingQuality.v1Profile(context) && context.requiredPatterns().containsAll(TrainingQuality.coveragePatterns())) {
            for (var daysOption : dayChoices) {
                var compact = construct(daysOption, available, context, rule, catalogue, limits, 0, false, true, false, false);
                if (compact.plan()!=null && validator.validate(context,compact.plan(),rule,catalogue).isEmpty())
                    return compact;
            }
        }
        return insufficient("INSUFFICIENT_ELIGIBLE_EXERCISES_OR_SESSION_BUDGET");
    }

    // Internal ranking only. Never change the allowed dose, volume, recovery or equipment.
    // Compare schedules at the highest feasible frequency first. Rotating the starting day
    // avoids spending a whole muscle budget on the first adjacent pair of weekdays.
    private Draft compareWeeks(List<List<DayOfWeek>> choices, Map<DayOfWeek,Integer> available,
                               Context context, Rule rule, Map<Long,Candidate> catalogue, Limits limits) {
        Draft best = null;
        int score = Integer.MIN_VALUE;
        for (var days : choices) {
            if (best != null && days.size() < best.plan().sessions().size()) break;
            for (int strategy = 0; strategy < 8; strategy++) {
              boolean rotate = strategy >= 4;
              int mode = strategy % 4;
              for (int offset = 0; offset < days.size(); offset++) {
                var draft = construct(days, available, context, rule, catalogue, limits,
                        offset, mode >= 1, mode >= 2, mode == 3, rotate);
                if (draft.plan() == null) continue;
                var week = draft.plan().sessions();
                var totals = volume.calculate(week, catalogue);
                if (week.stream().noneMatch(d -> d.blocks().stream().anyMatch(b -> b.purpose()==Purpose.CORE))
                        || direct(totals, Muscle.HAMSTRINGS) == 0) continue;
                int value = quality(week, totals, limits, draft.selection(), context, catalogue, available);
                // A rotated week must offer a measurable gain at the same frequency.
                if (rotate && best != null) {
                    int gain = distinct(draft) - distinct(best);
                    if (gain <= 0 || value + 6 * gain <= score) continue;
                } else if (value < score || (value == score && best != null && (distinct(draft)<distinct(best)
                        || shortfall(context,draft,catalogue,available)>=shortfall(context,best,catalogue,available)))) continue;
                if (validator.validate(context,draft.plan(),rule,catalogue).isEmpty()) {
                    best = draft;
                    score = value;
                }
                }
            }
        }
        return best;
    }

    // Tie-break equally useful prescriptions by daily shortfall after preparation and ramp-up.
    private long daysAtTarget(Context context,Draft draft,Map<Long,Candidate> pool,Map<DayOfWeek,Integer> slots){
        return draft.plan().sessions().stream().filter(day->shortfall(context,List.of(day),pool,slots)==0).count();
    }

    private long shortfall(Context ctx,Draft draft,Map<Long,Candidate> catalogue,Map<DayOfWeek,Integer> available) {
        return shortfall(ctx,draft.plan().sessions(),catalogue,available);
    }

    private long shortfall(Context ctx,List<Session> week,Map<Long,Candidate> catalogue,Map<DayOfWeek,Integer> available) {
        long loss=0;
        for(var day:week){
            int raw=duration.calculate(day,catalogue).totalSeconds();
            int target=available.get(day.day())*60;
            int ramp=SessionDurationCalculator.approach(ctx,day,catalogue,raw).stream()
                    .mapToInt(SessionDurationCalculator.Ramp::seconds).sum();
            int total=ctx.mainBlockDuration() ? duration.mainSeconds(day,catalogue) : SessionDurationCalculator.preparedSeconds(ctx,day,raw+ramp,target);
            long deficit=Math.max(0,targetPercent*10L-total*1000L/target);
            loss+=deficit*deficit;
        }
        return loss;
    }
    private boolean betterCalendar(Draft candidate, Draft current, Context ctx, Map<Long,Candidate> catalogue,
                                   Limits limits, Map<DayOfWeek,Integer> available) {
        var days = candidate.plan().sessions();
        var previous = current.plan().sessions();
        if (days.stream().anyMatch(d -> d.blocks().stream().filter(b -> b.purpose()==Purpose.WORK).count()<2)) return false;
        if (days.stream().mapToInt(WeeklyPrescriptionPlanner::workSets).sum()
                > previous.stream().mapToInt(WeeklyPrescriptionPlanner::workSets).sum()) return false;
        if (days.size()>previous.size()) return true;
        if (shortfall(ctx,current,catalogue,available)==0 && shortfall(ctx,candidate,catalogue,available)>0) return false;
        if (distinct(candidate)<distinct(current)) return false;
        if (splitCost(days,catalogue)<=splitCost(previous,catalogue)
                && shortfall(ctx,candidate,catalogue,available)<shortfall(ctx,current,catalogue,available)
                && quality(days,volume.calculate(days,catalogue),limits,candidate.selection(),ctx,catalogue,available)
                >= quality(previous,volume.calculate(previous,catalogue),limits,current.selection(),ctx,catalogue,available)) return true;
        return quality(days,volume.calculate(days,catalogue),limits,candidate.selection(),ctx,catalogue,available)
              > quality(previous,volume.calculate(previous,catalogue),limits,current.selection(),ctx,catalogue,available);
    }

    private static int distinct(Draft draft) {
        return (int) draft.selection().stream().map(Selection::exerciseId).distinct().count();
    }

    // Repack a validated week. Never clone a work set or split an OPT pair.
    private Draft redistribute(Draft base, List<List<DayOfWeek>> choices, Context context, Rule rule,
                               Map<Long,Candidate> catalogue, Map<DayOfWeek,Integer> available, Limits limits) {
        var work = new ArrayList<Block>();
        var core = new ArrayList<Block>();
        for (var day : base.plan().sessions()) for (var block : day.blocks()) {
            if (block.items().size()!=1) return base;
            if (block.purpose()==Purpose.WORK) work.add(block);
            else if (block.purpose()==Purpose.CORE) core.add(block);
            else return base;
        }
        if (context.requestedDays() <= base.plan().sessions().size() || work.size()<10) return base;
        work.sort(Comparator.comparingInt(b -> family(b,catalogue)));
        work.addAll(core);
        int[] budget = {9000};
        int target = 0;
        Draft best = null;
        int bestCost = Integer.MAX_VALUE;
        long bestLoss=Long.MAX_VALUE;
        for (var days : choices) {
            int n = days.size();
            if (n <= 4 || (best!=null && n<target)) break;
            if (work.size()-core.size()<2*n) continue;
            target=n;
            // P = push, R = pull, L = legs, U = upper, F = mixed.
            for (String pattern : List.of("PRLULPR","ULULULU","PRLPRLP","FFFFFFF","LUPLRUP","PLRULPR","RLPULRP","LULULUL")) {
                var week = new ArrayList<Session>();
                days.forEach(d -> week.add(new Session(d,new ArrayList<>())));
                if (budget[0] <= 0) return best == null ? base : best;
                int[] attempt = {Math.min(600,budget[0])};
                int initial = attempt[0];
                boolean placed = place(work,0,week,pattern,catalogue,available,limits,attempt);
                budget[0] -= initial - attempt[0];
                if (!placed) continue;
                // Preserve paired protocols outside this OPT 3 branch. Perform technical
                // compounds before isolation and finish with trunk work.
                for (var session:week) session.blocks().sort(Comparator.comparingInt(block -> order(block,catalogue)));
                // A swap of whole sessions preserves volume. Recheck calendar gaps,
                // including the boundary between Sunday and Monday.
                int current=splitCost(week,catalogue);
                for(int x=0;x<n;x++) for(int y=x+1;y<n;y++) {
                    var first=week.get(x);
                    var second=week.get(y);
                    week.set(x,new Session(first.day(),second.blocks()));
                    week.set(y,new Session(second.day(),first.blocks()));
                    int proposed=splitCost(week,catalogue);
                    if (proposed < current && validator.volumeIssues(week,catalogue,limits).isEmpty()
                            && duration.calculate(week.get(x),catalogue).totalSeconds()<=available.get(first.day())*60
                            && duration.calculate(week.get(y),catalogue).totalSeconds()<=available.get(second.day())*60) {
                        current=proposed;
                    } else {
                        week.set(x,first);
                        week.set(y,second);
                    }
                }
                reduceOverlap(week,catalogue,available,limits,context);
                var fixed = week.stream().map(s -> new Session(s.day(), List.copyOf(s.blocks()))).toList();
                var plan = new Plan(rule.version(),policy.version,fixed);
                int cost = splitCost(fixed,catalogue);
                if (cost>bestCost) continue;
                long loss=shortfall(context,fixed,catalogue,available);
                if ((cost==bestCost && loss>=bestLoss) || !validator.validate(context,plan,rule,catalogue).isEmpty()) continue;
                bestLoss=loss;
                var remaining = new ArrayList<>(base.selection());
                var moved = new ArrayList<Selection>();
                for (var session : fixed) for (var block : session.blocks()) {
                    long id = block.items().getFirst().dose().exerciseId();
                    var v = remaining.stream().filter(x -> x.exerciseId()==id).findFirst().orElseThrow();
                    remaining.remove(v);
                    moved.add(new Selection(session.day(),id,v.catalogRevision(),v.name(),v.score(),v.factors()));
                }
                best = new Draft(plan,List.copyOf(moved),List.of());
                bestCost = cost;
            }
        }
        return best==null ? base : best;
    }

    // Do not fill spare minutes. Only move an existing block if it reduces the
    // overall cost and preserves at least two direct exposures when already present.
    private void reduceOverlap(List<Session> week,Map<Long,Candidate> catalogue,
                               Map<DayOfWeek,Integer> available,Limits limits, Context ctx) {
        long loss=shortfall(ctx,week,catalogue,available);
        var baseline=volume.calculate(week,catalogue);
        int score=splitCost(week,catalogue);
        for(int pass=0;pass<3;pass++) {
            List<Session> best=null;
            for(int i=0;i<week.size();i++) {
                var source=week.get(i);
                if(source.blocks().stream().filter(b->b.purpose()==Purpose.WORK).count()<=2) continue;
                for(var block:source.blocks()) {
                    if(block.purpose()!=Purpose.WORK) continue;
                    var lift=catalogue.get(block.items().getFirst().dose().exerciseId());
                    for(int j=0;j<week.size();j++) {
                        var dest=week.get(j);
                        if(i==j || dest.blocks().stream().anyMatch(b->redundant(lift,catalogue.get(b.items().getFirst().dose().exerciseId())))) continue;
                        var trial=new ArrayList<>(week);
                        var left=new ArrayList<>(source.blocks());
                        left.remove(block);
                        var right=new ArrayList<>(dest.blocks());
                        int pos=0;
                        while(pos<right.size() && order(right.get(pos),catalogue)<=order(block,catalogue)) pos++;
                        right.add(pos,block);
                        trial.set(i,new Session(source.day(),left));
                        trial.set(j,new Session(dest.day(),right));
                        int next=splitCost(trial,catalogue);
                        if(next>score || duration.calculate(trial.get(j),catalogue).totalSeconds()>available.get(dest.day())*60
                                || !validator.volumeIssues(trial,catalogue,limits).isEmpty()) continue;
                        long trialLoss=shortfall(ctx,trial,catalogue,available);
                        if(next==score && trialLoss>=loss) continue;
                        var counts=volume.calculate(trial,catalogue);
                        if(baseline.entrySet().stream().anyMatch(e->counts.get(e.getKey()).workDays()<Math.min(2,e.getValue().workDays()))) continue;
                        score=next;
                        loss=trialLoss;
                        best=trial;
                    }
                }
            }
            if(best==null) break;
            Collections.copy(week,best);
        }
    }

    private static int order(Block block,Map<Long,Candidate> catalogue) {
        if(block.purpose()==Purpose.CORE) return 3;
        var lift=catalogue.get(block.items().getFirst().dose().exerciseId());
        if(lift.metadata().articulation()==Articulation.SINGLE_JOINT) return 2;
        return spinalDemand(lift)?0:1;
    }

    private static char family(Block b, Map<Long,Candidate> catalogue) {
        var m = catalogue.get(b.items().getFirst().dose().exerciseId()).metadata();
        return WeekComposition.family(m);
    }

    private boolean place(List<Block> blocks,int i,List<Session> week,String pattern,
                          Map<Long,Candidate> catalogue,Map<DayOfWeek,Integer> available,Limits limits,int[] budget) {
        if (i==blocks.size()) return true;
        if (--budget[0]<0) return false;
        var block=blocks.get(i);
        boolean core=block.purpose()==Purpose.CORE;
        var item=catalogue.get(block.items().getFirst().dose().exerciseId());
        var order=new ArrayList<>(week);
        order.sort(Comparator.comparingInt(s -> {
            char slot=pattern.charAt(week.indexOf(s)), group=family(block,catalogue);
            boolean fits=core || slot=='F' || slot==group || (slot=='U' && group!='L');
            return workSets(s)+(fits?0:6);
        }));
        for (var day:order) {
            if (budget[0]<0) return false;
            if (day.blocks().stream().anyMatch(b -> core ? b.purpose()==Purpose.CORE :
                    redundant(item,catalogue.get(b.items().getFirst().dose().exerciseId())))) continue;
            day.blocks().add(block);
            int need=week.stream().mapToInt(s->Math.max(0,2-(int)s.blocks().stream()
                    .filter(b->b.purpose()==Purpose.WORK).count())).sum();
            if (need<=blocks.size()-i-1 && (!core || need==0)
                    && duration.calculate(day,catalogue).totalSeconds()<=available.get(day.day())*60
                    && validator.volumeIssues(week,catalogue,limits).isEmpty()
                    && place(blocks,i+1,week,pattern,catalogue,available,limits,budget)) return true;
            day.blocks().removeLast();
        }
        return false;
    }

    private static int direct(Map<Muscle, MuscleVolume> totals, Muscle muscle) {
        var entry = totals.get(muscle);
        return entry == null ? 0 : entry.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0)).direct();
    }

    private static boolean spinalDemand(Candidate candidate) {
        return candidate.metadata().primaryMuscles().contains(Muscle.ERECTOR_SPINAE)
                || candidate.metadata().secondaryMuscles().contains(Muscle.ERECTOR_SPINAE);
    }

    // Ranking only. The validator still counts every indirect set towards its safety cap.
    private static int overlapCost(Candidate c,Map<Muscle,MuscleVolume> totals,Limits limits,Context ctx) {
        if (ctx.highEffortIds().contains(c.id()) || Boolean.FALSE.equals(ctx.latestTolerated().get(c.id()))) return 5000;
        int cost = 0;
        for(var m:c.metadata().secondaryMuscles()) {
            var v=totals.get(m);
            if(v==null) continue;
            var count=v.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0));
            cost+=100*(count.direct()+count.indirect())/limits.totalSets();
        }
        return cost*5+(spinalDemand(c)?1600:0);
    }

    private static int splitCost(List<Session> week,Map<Long,Candidate> catalogue) {
        int cost=0;
        for (int i=0;i<week.size();i++) {
            var day=week.get(i);
            var next=week.get((i+1)%week.size());
            var main=day.blocks().stream().filter(b->b.purpose()==Purpose.WORK).toList();
            int families=(int)main.stream().map(b->family(b,catalogue)).distinct().count();
            cost+=workSets(day)*workSets(day)+4*(families-1);
            var lifts=main.stream().map(b->catalogue.get(b.items().getFirst().dose().exerciseId())).toList();
            if(lifts.stream().filter(WeeklyPrescriptionPlanner::spinalDemand).count()>1) cost+=40;
            if(day.day().plus(1)!=next.day()) continue;
            for(var c:lifts) for(var b:next.blocks()) {
                if(b.purpose()!=Purpose.WORK) continue;
                var adjacent=catalogue.get(b.items().getFirst().dose().exerciseId());
                if (spinalDemand(c) && spinalDemand(adjacent)) cost+=24;
                var m=adjacent.metadata();
                if(!Collections.disjoint(c.metadata().primaryMuscles(),m.secondaryMuscles())
                        || !Collections.disjoint(c.metadata().secondaryMuscles(),m.primaryMuscles())) cost+=14;
                if(!Collections.disjoint(c.metadata().secondaryMuscles(),m.secondaryMuscles())) cost+=2;
            }
        }
        return cost;
    }

    private int quality(List<Session> week, Map<Muscle, MuscleVolume> totals, Limits limits,
                        List<Selection> selection, Context context, Map<Long,Candidate> catalogue,
                        Map<DayOfWeek,Integer> available) {
        int value = 0;
        // Diminishing benefit for major movers, without demanding isolation of every synergist.
        for (var m : List.of(Muscle.PECTORALS, Muscle.LATISSIMUS_DORSI, Muscle.DELTOIDS,
                Muscle.QUADRICEPS, Muscle.GLUTEALS, Muscle.HAMSTRINGS)) {
            int sets = direct(totals,m);
            value += Math.min(sets,6)*6 + Math.min(sets,Math.min(10,limits.directSets()))*2;
            if (sets > 0 && totals.get(m).workDays() >= 2) value += 5;
        }
        // Reward first direct exposure when synergists have not exhausted the weekly budget.
        if (context.readiness().goal()==Goal.HYPERTROPHY) {
            for (var m : List.of(Muscle.BICEPS,Muscle.TRICEPS,Muscle.CALVES)) {
                if (direct(totals,m)>0) value+=6;
            }
        }
        // Prefer useful variation within a pattern, not extra movements for their own sake.
        for (var entry : totals.values()) {
            var work=entry.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0));
            if (work.indirect()>0 && work.direct()+work.indirect()>=limits.totalSets()) value-=4;
        }
        for(var selected:selection) {
            if (context.highEffortIds().contains(selected.exerciseId())) value-=12;
            if (Boolean.TRUE.equals(context.latestTolerated().get(selected.exerciseId()))) value+=4;
        }
        int repeats = selection.size() - (int)selection.stream().map(Selection::exerciseId).distinct().count();
        value -= 3 * repeats;
        if (TrainingQuality.v1Profile(context)) {
            var seen = new HashSet<Long>();
            for (var entry : selection) {
                long id=entry.exerciseId();
                if (seen.add(id) || context.preferredIds().contains(id)
                        || Boolean.TRUE.equals(context.latestTolerated().get(id))) continue;
                var c=catalogue.get(id);
                if(c!=null && catalogue.values().stream().anyMatch(a->a.id()!=id && redundant(c,a)
                        && !context.highEffortIds().contains(a.id())
                        && !Boolean.FALSE.equals(context.latestTolerated().get(a.id())))) value-=5;
            }
            for(var m:List.of(Muscle.QUADRICEPS,Muscle.GLUTEALS,Muscle.HAMSTRINGS)){
                var count=totals.containsKey(m) ? totals.get(m).byPurpose().get(Purpose.WORK) : null;
                if(count!=null && count.direct()>0) value+=Math.min(6,count.direct())*4;
            }
            // Prefer comparable exposure of opposing patterns when both have eligible work.
            for (var pair:List.of(List.of(Muscle.PECTORALS,Muscle.RHOMBOIDS),
                                  List.of(Muscle.DELTOIDS,Muscle.LATISSIMUS_DORSI))) {
                int push=direct(totals,pair.getFirst()),pull=direct(totals,pair.getLast());
                if(push>0 && pull>0) value+=Math.min(push,pull)*3 - Math.abs(push-pull)*2;
            }
        }

        int shortest = 100;
        int usage = 0;
        for (var day : week) {
            long demands = day.blocks().stream().filter(b -> b.purpose()==Purpose.WORK)
                    .flatMap(b -> b.items().stream())
                    .filter(i -> spinalDemand(catalogue.get(i.dose().exerciseId()))).count();
            value -= (int) Math.max(0, demands - 1) * 25;
            int seconds=duration.calculate(day,catalogue).totalSeconds();
            int requested=60*available.get(day.day());
            int ramp=SessionDurationCalculator.approach(context,day,catalogue,seconds).stream()
                    .mapToInt(SessionDurationCalculator.Ramp::seconds).sum();
            int share=(context.mainBlockDuration() ? duration.mainSeconds(day,catalogue) : SessionDurationCalculator.preparedSeconds(context,day,seconds+ramp,requested))*100/requested;
            usage += Math.min(targetPercent,share);
            // Give each day reaching the requested window a modest preference.
            if (share>=targetPercent && share<=100) value+=6;
            else value-=Math.min(10, Math.max(0,targetPercent-share)/2);
            shortest = Math.min(shortest,share);
            if (day.blocks().stream().filter(b -> b.purpose()==Purpose.WORK).count() < 2) value -= 50;
        }
        return value + Math.min(targetPercent,shortest)/2 + usage/week.size()/2
                + (int) selection.stream().filter(s -> context.preferredIds().contains(s.exerciseId())).count()*5;
    }

    private Draft personalizedWeek(Context ctx, Rule rule, Map<Long,Candidate> pool, Limits limits,
                                  Map<DayOfWeek,Integer> available, List<List<DayOfWeek>> calendars) {
        for (var groups : ctx.weeklyGroups()) {
            for (String group : groups) {
                if (pool.values().stream().noneMatch(c -> WeeklyFocus.priority(List.of(group), c) > 0)) {
                    return insufficient("WEEKLY_FOCUS_UNAVAILABLE:" + group);
                }
            }
        }
        // Try only the requested frequency. No silent reduction to a shorter plan.
        for (var days : calendars) {
            var budget = new EnumMap<>(available);
            for (int i = 0; i < days.size(); i++) {
                if (!ctx.mainBlockDuration() && WeeklyFocus.trunk(ctx.weeklyGroups().get(i))) {
                    budget.computeIfPresent(days.get(i), (d,m) -> m - CORE_SEARCH_RESERVE_MINUTES);
                }
            }
            Draft best = null;
            long deficit = Long.MAX_VALUE;
            var layout=new WeekComposition(ctx,rule,pool,validator,duration,targetPercent);
            // Keep the first feasible calendar. Compare rotations and dose strategies on that calendar only.
            for (int offset = 0; offset < days.size(); offset++) {
                int strategies = ctx.mainBlockDuration() && TrainingQuality.v1Profile(ctx)
                        && ctx.recovery() == Recovery.NORMAL && ctx.highEffortIds().isEmpty() ? 3 : 1;
                for (int mode = 0; mode < strategies; mode++) {
                    var draft = construct(days, budget, ctx, rule, pool, limits, offset,
                            mode != 2, mode == 1, false, false);
                    if (draft.plan() == null || !validator.validate(ctx, draft.plan(), rule, pool).isEmpty()) continue;
                    if (strategies == 1) return draft;
                    // All strategies construct unordered blocks. Compare only after sequencing each day.
                    var ordered=new Plan(draft.plan().protocolVersion(),draft.plan().policyVersion(),
                            draft.plan().sessions().stream().map(layout::order).toList());
                    if(!validator.validateGenerated(ctx,ordered,rule,pool).isEmpty()) continue;
                    draft=new Draft(ordered,draft.selection(),draft.issues());
                    if (best != null && !TrainingQuality.assessPlan(best.plan(), pool).gaps()
                            .containsAll(TrainingQuality.assessPlan(draft.plan(), pool).gaps())) continue;
                    var preview=fitMain(ctx,rule,pool,draft);
                    long candidate = shortfall(ctx, preview, pool, available);
                    if (candidate < deficit) {
                        best = draft;
                        deficit = candidate;
                    }
                    if (deficit == 0) return best;
                }
            }
            if (best != null) return best;
        }
        return insufficient("WEEKLY_FOCUS_INCOMPATIBLE");
    }

    private Draft construct(List<DayOfWeek> days, Map<DayOfWeek, Integer> available, Context context, Rule rule,
                            Map<Long, Candidate> catalogue, Limits limits, int offset, boolean reserveVolume, boolean timeAware, boolean balance, boolean rotate) {
        var sessions = new ArrayList<Session>();
        days.forEach(day -> sessions.add(new Session(day, new ArrayList<>())));
        var selections = new ArrayList<Selection>();
        var covered = EnumSet.noneOf(Pattern.class);
        boolean added;
        do {
            added = false;
            // Once the main patterns are represented, allocate additional work to lighter days first.
            var allocation = new ArrayList<>(sessions);
            Collections.rotate(allocation, -offset);
            if (context.readiness().goal() == Goal.HYPERTROPHY
                    && covered.containsAll(TrainingQuality.coveragePatterns())) {
                allocation.sort(Comparator.comparingInt(day -> day.blocks().stream()
                        .flatMap(block -> block.items().stream()).mapToInt(item -> item.dose().sets()).sum()));
            }
            // Try a second allocation using actual time, including unilateral work and rests.
            if (timeAware) allocation.sort(Comparator.comparingDouble(s ->
                    (double) duration.budgetSeconds(context,s,catalogue)/available.get(s.day())));
            for (var session : allocation) {
                var muscleSets = new EnumMap<Muscle, Integer>(Muscle.class);
                var accumulated = volume.calculate(sessions, catalogue);
                accumulated.forEach((muscle, amounts) ->
                        muscleSets.put(muscle, amounts.byPurpose().getOrDefault(Purpose.WORK, new Counts(0, 0)).direct()));
                var used = new HashSet<Long>();
                session.blocks().forEach(block -> block.items().forEach(item -> used.add(item.dose().exerciseId())));
                var dayPatterns = EnumSet.noneOf(Pattern.class);
                used.forEach(id -> dayPatterns.addAll(catalogue.get(id).metadata().patterns()));
                // Spread overlapping presses before allocating additional work for the same chain.
                // Compare a balanced alternative with the usual split. Recovery and total caps still apply.
                boolean splitPresses = !(balance && !rotate && TrainingQuality.v1Profile(context)
                        && context.recovery()==Recovery.NORMAL) && rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT
                        && TrainingQuality.minimumGap(days) >= limits.minRecoveryDays()
                        && TrainingQuality.press(dayPatterns);
                boolean coverFirst = timeAware && !reserveVolume;
                boolean vary = balance && !rotate && TrainingQuality.v1Profile(context);
                List<String> missing = List.of();
                if (context.weeklyGroups() != null) {
                    var direct = EnumSet.noneOf(Muscle.class);
                    used.forEach(id -> direct.addAll(catalogue.get(id).metadata().primaryMuscles()));
                    missing = WeeklyFocus.missing(context, days.indexOf(session.day()), direct);
                }
                var targets = missing;
                var assistingToday=EnumSet.noneOf(Muscle.class);
                if(vary) used.forEach(id->assistingToday.addAll(catalogue.get(id).metadata().secondaryMuscles()));
                var ranked = catalogue.values().stream()
                        // One optional search strategy avoids repeating a lift whose prime movers
                        // already assist another lift today. Other strategies remain available.
                        .filter(c -> !vary || context.preferredIds().contains(c.id())
                                || Boolean.TRUE.equals(context.latestTolerated().get(c.id()))
                                || Collections.disjoint(c.metadata().primaryMuscles(),assistingToday)
                                || selections.stream().noneMatch(s->s.exerciseId()==c.id()))
                        .filter(c -> !coverFirst || c.metadata().patterns().stream()
                            .anyMatch(p -> context.requiredPatterns().contains(p) && !covered.contains(p)))
                        .filter(candidate -> !splitPresses || !TrainingQuality.press(candidate.metadata().patterns())).filter(candidate -> !used.contains(candidate.id()) && !TrainingQuality.core(candidate.id(), candidate.metadata()))
                        .filter(candidate -> rule.phase() != OptPhase.MUSCULAR_DEVELOPMENT || used.stream()
                                .map(catalogue::get).noneMatch(other -> redundant(candidate, other)))
                        .filter(candidate -> rule.paired() || !"nasm_estabilizacao".equals(rule.id())
                                || !dayPatterns.containsAll(candidate.metadata().patterns()))
                        .map(candidate -> ranker.rank(candidate, context, covered, muscleSets))
                        .sorted(Comparator.comparingInt((Ranked item) -> item.score() + WeeklyFocus.priority(targets, item.candidate())
                                - (rotate && !context.preferredIds().contains(item.candidate().id()) && selections.stream().anyMatch(s -> s.exerciseId()==item.candidate().id()) ? 1500 : 0)
                                - (balance ? overlapCost(item.candidate(),accumulated,limits,context) : 0)
                                - (coverFirst && item.candidate().metadata().laterality()!=Laterality.BILATERAL ? 10000 : 0)
                                - (timeAware ? 120 * item.candidate().metadata().primaryMuscles().stream()
                                    .mapToInt(m -> muscleSets.getOrDefault(m,0)).max().orElse(0) : 0)
                                - (reserveVolume && spinalDemand(item.candidate()) ? 900 : 0)
                                - (balance && selections.stream().anyMatch(s -> s.exerciseId()==item.candidate().id()) ? 1100 : 0)
                                - (reserveVolume && selections.stream().anyMatch(s -> s.exerciseId()==item.candidate().id()) ? 350 : 0)).reversed().thenComparingLong(item -> item.candidate().id()))
                        .toList();
                var choice = choose(ranked, context, rule, sessions, session, available.get(session.day()), catalogue, limits, reserveVolume);
                if (choice.isEmpty()) continue;
                for (var rank : choice) {
                    var exercise = rank.candidate();
                    covered.addAll(exercise.metadata().patterns());
                    selections.add(new Selection(session.day(), exercise.id(), exercise.revision(), exercise.name(),
                            rank.score(), rank.factors()));
                }
                added = true;
            }
        } while (added);
        if (sessions.stream().anyMatch(session -> session.blocks().isEmpty()) || !covered.containsAll(context.requiredPatterns())) {
            return insufficient("REQUIRED_COVERAGE_OR_MINIMUM_DOSE_UNAVAILABLE");
        }
        var coreOrder = new ArrayList<>(sessions);
        if (timeAware) coreOrder.sort(Comparator.comparingDouble(s ->
                (double) duration.budgetSeconds(context,s,catalogue)/available.get(s.day())));
        if (context.weeklyGroups() != null) {
            coreOrder.sort(Comparator.comparing(session -> !WeeklyFocus.trunk(context.weeklyGroups().get(days.indexOf(session.day())))));
        }
        TrainingQuality.addCore(context, rule, catalogue, coreOrder, selections, PrescriptionValidator.availability(context), limits, duration, validator);
        if (rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT && context.readiness().goal() == Goal.HYPERTROPHY
                && context.recovery() == Recovery.NORMAL && sessions.size() >= 3 && context.weeklyGroups() == null)
            distributeWork(sessions, selections, available, catalogue, limits);
        if (reserveVolume && rule.phase() == OptPhase.MUSCULAR_DEVELOPMENT)
            restoreTargetSets(context, rule, sessions, available, catalogue, limits,false);
        var immutable = sessions.stream().map(session -> new Session(session.day(), List.copyOf(session.blocks()))).toList();
        return new Draft(new Plan(rule.version(), policy.version, immutable), List.copyOf(selections), List.of());
    }


    private record Move(Session from, Session to, Block block, int gain) {}

    private static int workSets(Session day) {
        return day.blocks().stream().filter(b -> b.purpose() == Purpose.WORK)
                .mapToInt(b -> b.items().getFirst().dose().sets()).sum();
    }

    // Reserve capacity for movement coverage first. Restore only the individual target,
    // never extending demanding work or filling spare minutes for their own sake.
    private void restoreTargetSets(Context context, Rule rule, List<Session> week,
                                   Map<DayOfWeek,Integer> available, Map<Long,Candidate> catalogue, Limits limits, boolean afterRotation) {
        var restored = new HashSet<Long>();
        var ordered = new ArrayList<>(week);
        ordered.sort(Comparator.comparingInt(s -> duration.calculate(s, catalogue).totalSeconds()));
        for (var session : ordered) {
            var blocks = session.blocks();
            for (int i = 0; i < blocks.size(); i++) {
                var block = blocks.get(i);
                if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
                var item = block.items().getFirst();
                var d = item.dose();
                var c = catalogue.get(d.exerciseId());
                if (afterRotation && (!Boolean.TRUE.equals(context.latestTolerated().get(c.id())) || restored.contains(c.id()))) continue;
                if (context.highEffortIds().contains(c.id()) || spinalDemand(c)
                        || d.sets() >= TrainingQuality.dose(context,rule,c,limits).sets()) continue;
                var totals = volume.calculate(week, catalogue);
                if (Boolean.FALSE.equals(context.latestTolerated().get(c.id()))) continue;
                if (c.metadata().primaryMuscles().stream().anyMatch(m -> {
                    var metrics=totals.get(m).byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0));
                    int target = Boolean.TRUE.equals(context.latestTolerated().get(c.id()))
                            ? limits.directSets() : Math.min(10,limits.directSets());
                    return metrics.direct()>=target || metrics.direct()+metrics.indirect()>=limits.totalSets();
                })) continue;
                var adjusted = new OptPhasePolicy.ExerciseDose(c.id(), c.revision(), d.role(), d.sets()+1,
                        d.reps(), d.tempo(), d.percent1rm(), false);
                blocks.set(i, new Block(Purpose.WORK, List.of(new Item(adjusted, item.holdSeconds())),
                        0, block.restAfterRoundSeconds()));
                if (duration.budgetSeconds(context, session, catalogue) > available.get(session.day()) * 60
                        || !validator.volumeIssues(week,catalogue,limits).isEmpty()) blocks.set(i,block);
                else restored.add(c.id());
            }
        }
    }

    private int load(Session session,Map<Long,Candidate> catalogue,Map<DayOfWeek,Integer> available) {
        return duration.calculate(session,catalogue).totalSeconds()*1000/(60*available.get(session.day()));
    }
    // Time breaks ties on set balance. Bound moves because final rests can vary by ordering.
    private void distributeWork(List<Session> week, List<Selection> selections, Map<DayOfWeek,Integer> available,
                                Map<Long,Candidate> catalogue, Limits limits) {
        for (int moves=0; moves<week.size()*3; moves++) {
            Move best = null;
            var baseline = volume.calculate(week, catalogue);
            for (var from : week) {
                if (from.blocks().stream().filter(b -> b.purpose() == Purpose.WORK).count() <= 2) continue;
                for (var block : from.blocks()) {
                    if (block.purpose() != Purpose.WORK || block.items().size() != 1) continue;
                    var dose = block.items().getFirst().dose();
                    var candidate = catalogue.get(dose.exerciseId());
                    for (var to : week) {
                        int gain = dose.sets() * (workSets(from) - workSets(to) - dose.sets());
                        if (gain < 0 || to.blocks().size() >= 30) continue;
                        if (to.blocks().stream().flatMap(b -> b.items().stream())
                                .anyMatch(i -> redundant(candidate, catalogue.get(i.dose().exerciseId())))) continue;
                        var trial = new ArrayList<>(week);
                        var left = new ArrayList<>(from.blocks());
                        left.remove(block);
                        var right = new ArrayList<>(to.blocks());
                        right.addFirst(block);
                        var next = new Session(to.day(), right);
                        trial.set(week.indexOf(from), new Session(from.day(), left));
                        trial.set(week.indexOf(to), next);
                        int oldGap = Math.abs(load(from,catalogue,available)-load(to,catalogue,available));
                        int newGap = Math.abs(load(trial.get(week.indexOf(from)),catalogue,available)-load(next,catalogue,available));
                        gain = gain*1001 + oldGap - newGap;
                        if (gain <= (best == null ? 0 : best.gain())) continue;
                        if (duration.calculate(next, catalogue).totalSeconds() <= available.get(to.day()) * 60
                                && validator.volumeIssues(trial, catalogue, limits).isEmpty()
                                && volume.calculate(trial, catalogue).entrySet().stream().allMatch(entry ->
                                    entry.getValue().workDays() >= baseline.get(entry.getKey()).workDays()))
                            best = new Move(from, to, block, gain);
                    }
                }
            }
            if (best == null) return;
            var move = best;
            move.from().blocks().remove(move.block());
            move.to().blocks().addFirst(move.block());
            long id = move.block().items().getFirst().dose().exerciseId();
            selections.replaceAll(v -> v.day() == move.from().day() && v.exerciseId() == id
                    ? new Selection(move.to().day(), id, v.catalogRevision(), v.name(), v.score(), v.factors()) : v);
        }
    }

    static boolean redundant(Candidate next, Candidate previous) {
        var a = next.metadata();
        var b = previous.metadata();
        return a.patterns().equals(b.patterns()) && a.primaryMuscles().equals(b.primaryMuscles());
    }

    private List<Ranked> choose(List<Ranked> ranked, Context context, Rule rule, List<Session> sessions, Session session,
                                int minutes, Map<Long, Candidate> catalogue, Limits limits, boolean reserveVolume) {
        if (session.blocks().size() >= 30) return List.of(); // Structural HTTP bound.
        boolean heavy = rule.phase() == OptPhase.MAXIMAL_STRENGTH || rule.phase() == OptPhase.POWER;
        for (var first : ranked) {
            if (heavy && first.candidate().metadata().articulation() != Articulation.MULTI_JOINT) continue;
            if (!rule.paired()) {
                if (tryBlock(context, List.of(first), rule, sessions, session, minutes, catalogue, limits, reserveVolume)) return List.of(first);
                continue;
            }
            for (var second : ranked) {
                var a = first.candidate();
                var b = second.candidate();
                if (!compatiblePair(a,b,rule,context)) continue;
                if (tryBlock(context, List.of(first, second), rule, sessions, session, minutes, catalogue, limits, reserveVolume)) return List.of(first, second);
            }
        }
        return List.of();
    }

    static boolean compatiblePair(Candidate a, Candidate b, Rule rule, Context context) {
        if (a.id() == b.id() || !OptPhasePolicy.compatiblePatterns(rule, a.metadata().patterns(), b.metadata().patterns())
                || Collections.disjoint(a.metadata().primaryMuscles(), b.metadata().primaryMuscles())) return false;
        if (rule.phase()==OptPhase.POWER)
            return a.metadata().articulation()==Articulation.MULTI_JOINT
                    && ExerciseEligibilityFilter.roleAllowed(b.id(), rule.phase(), Role.POWER)
                    && context.observedPowerVariants().contains(b.id()) && !PrescriptionValidator.isIsometric(b);
        return b.metadata().stabilityDemand().ordinal()>a.metadata().stabilityDemand().ordinal();
    }

    private boolean tryBlock(Context context, List<Ranked> choice, Rule rule, List<Session> week, Session session, int minutes,
                             Map<Long, Candidate> catalogue, Limits limits, boolean reserveVolume) {
        var profile = TrainingQuality.dose(context, rule, choice.getFirst().candidate(), limits);
        if (reserveVolume && profile.sets() > rule.sequence().getFirst().sets().min())
            profile = new TrainingQuality.Target(rule.sequence().getFirst().sets().min(), profile.repetitions(),
                    profile.increase(), profile.rest());
        if (append(context, profile, choice, rule, week, session, minutes, catalogue, limits)) return true;
        var minimum = rule.sequence().getFirst();
        var compact = new TrainingQuality.Target(minimum.sets().min(), minimum.reps().min(), 0, profile.rest());
        return !profile.equals(compact) && append(context, compact, choice, rule, week, session, minutes, catalogue, limits);
    }

    private boolean append(Context context, TrainingQuality.Target profile, List<Ranked> choice, Rule rule, List<Session> week,
                           Session session, int minutes, Map<Long, Candidate> catalogue, Limits limits) {
        var items = new ArrayList<Item>();
        for (int i = 0; i < choice.size(); i++) {
            var candidate = choice.get(i).candidate();
            var dose = rule.sequence().get(i);
            boolean power = dose.role() == Role.POWER;
            items.add(new Item(new OptPhasePolicy.ExerciseDose(candidate.id(), candidate.revision(), dose.role(),
                    profile.sets(), TrainingQuality.reps(dose, profile), dose.tempo(), power ? null : TrainingQuality.intensity(dose, profile), power),
                    PrescriptionValidator.isIsometric(candidate) ? 7 : 0));
        }
        int rest = profile.rest();
        session.blocks().add(new Block(Purpose.WORK, List.copyOf(items), 0, rest));
        if (duration.budgetSeconds(context, session, catalogue) <= minutes * 60
                && validator.volumeIssues(week, catalogue, limits).isEmpty()) return true;
        session.blocks().removeLast();
        return false;
    }

    private static Draft insufficient(String reason) { return new Draft(null, List.of(), List.of(reason)); }
}
