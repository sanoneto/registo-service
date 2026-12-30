package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader.Day;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.aneto.registo_horas_service.security.CoachIndicators.Rate;

final class CoachHistory {
    static final ZoneId LISBON=ZoneId.of("Europe/Lisbon");
    enum Draft { NONE, TRAINER, NUTRITIONIST }
    record Movement(long exercise,long revision,int sets,Integer reps,BigDecimal peakKg) {}
    record Food(int entries,int planned,int comparable,int matched,int different,int unknown,
                String observedMatch,Long waterMl,int waterDays) {}
    record Window(LocalDate from,LocalDate through,int sessions,int trainingDays,int complete,int incomplete,
                  int unclassified,int sets,Integer reps,int missingReps,int missingLoads,Integer scheduled,
                  Integer attended,String attendance,List<Movement> exercises,Food nutrition,List<String> notes) {}
    record Change(long exercise,long revision,BigDecimal peakKgDelta,int setsDelta,Integer repsDelta) {}
    record Delta(Integer trainingDays,Integer completedSets,Integer reps,BigDecimal attendancePoints,
                 BigDecimal observedMatchPoints,Long waterMl) {}
    record Comparison(int days,Window current,Window previous,List<Change> changes,Delta delta) {}
    record Report(List<Comparison> comparisons,String weekly,String draft) {}
    record Source(LocalDate today,LocalDate start,LocalDate end,String version,Set<DayOfWeek> schedule,
                  List<Session> sessions,List<Day> diary,boolean limited) {}

    private static final class Totals {
        int sets, reps, missingReps, missingLoads;
        BigDecimal max;
        void add(SetInput input){
            sets++;
            if(input.actualReps()==null) missingReps++;
            else reps=Math.addExact(reps,input.actualReps());
            if(input.actualKg()==null) missingLoads++;
            else max=max==null?input.actualKg():max.max(input.actualKg());
        }
        Integer repetitions(){return sets==0 || missingReps>0?null:reps;}
    }
    private record Key(long exercise,long revision) {}

    private static Food food(List<Day> days,LocalDate from,LocalDate until){
        if(days==null) return null;
        int entries=0,planned=0,known=0,matched=0,waterDays=0;
        long water=0;
        for(var d:days){
            if(d.date().isBefore(from) || !d.date().isBefore(until)) continue;
            entries+=d.entries();
            planned+=d.planned();
            known+=d.comparable();
            matched+=d.matched();
            if(d.waterMl()!=null){waterDays++;water+=d.waterMl();}
        }
        return new Food(entries,planned,known,matched,known-matched,planned-known,
            new Rate(matched,known).display(),waterDays==0?null:water,waterDays);
    }

    static Window window(Source source,LocalDate from,LocalDate until){
        var notes=new ArrayList<String>();
        var active=new HashSet<LocalDate>();
        var attended=new HashSet<LocalDate>();
        var moves=new LinkedHashMap<Key,Totals>();
        var total=new Totals();
        int sessions=0,complete=0,incomplete=0;
        boolean comparable=!source.schedule().isEmpty() && !source.limited() && !from.isBefore(source.start())
            && (source.end()==null || !until.minusDays(1).isAfter(source.end()));
        for(var session:source.sessions()){
            var day=session.performedAt().atZone(LISBON).toLocalDate();
            if(day.isBefore(from) || !day.isBefore(until)) continue;
            sessions++;
            if(!source.version().equals(session.planVersion())) comparable=false;
            var details=session.details();
            if(details==null || details.sets()==null){comparable=false;continue;}
            if(details.completion()==Completion.COMPLETE) complete++;
            if(details.completion()==Completion.INCOMPLETE) incomplete++;
            for(var set:details.sets()){
                var input=set.observation();
                if(input==null || !Boolean.TRUE.equals(input.completed())) continue;
                active.add(day);
                if(source.schedule().contains(day.getDayOfWeek())) attended.add(day);
                total.add(input);
                if(input.exerciseId()!=null && input.exerciseRevision()!=null)
                    moves.computeIfAbsent(new Key(input.exerciseId(),input.exerciseRevision()),k->new Totals()).add(input);
            }
        }
        var movements=new ArrayList<Movement>();
        moves.forEach((key,t)->movements.add(new Movement(key.exercise(),key.revision(),t.sets,t.repetitions(),t.max)));
        int expected=(int)from.datesUntil(until).filter(d->source.schedule().contains(d.getDayOfWeek())).count();
        if(source.limited()) notes.add("Histórico limitado às 100 sessões mais recentes.");
        if(!comparable) notes.add("Sem calendário comparável para todo o período.");
        if(sessions>active.size()) notes.add("Há várias sessões no mesmo dia ou sessões sem séries concluídas.");
        if(total.missingReps>0 || total.missingLoads>0) notes.add("Há séries sem carga ou repetições registadas.");
        if(incomplete>0) notes.add("Há sessões registadas como incompletas.");
        var food=food(source.diary(),from,until);
        if(food!=null && food.unknown()>0) notes.add("Há refeições previstas sem correspondência inequívoca.");
        return new Window(from,until.minusDays(1),sessions,active.size(),complete,incomplete,
            sessions-complete-incomplete,total.sets,total.repetitions(),total.missingReps,total.missingLoads,
            comparable?expected:null,comparable?attended.size():null,
            comparable?new Rate(attended.size(),expected).display():null,movements,food,notes);
    }

    private static BigDecimal points(int a,int b,int c,int d){
        if(b==0 || d==0) return null;
        return new Rate(a,b).percent().orElseThrow().subtract(new Rate(c,d).percent().orElseThrow());
    }

    private static Delta difference(Window now,Window before,int days,boolean limited){
        var a=now.nutrition();
        var b=before.nutrition();
        boolean comparable=!limited && now.trainingDays()>0 && before.trainingDays()>0;
        return new Delta(comparable?now.trainingDays()-before.trainingDays():null,
            comparable?now.sets()-before.sets():null,
            comparable && now.reps()!=null && before.reps()!=null ? now.reps()-before.reps():null,
            comparable && now.scheduled()!=null && before.scheduled()!=null ?
                points(now.attended(),now.scheduled(),before.attended(),before.scheduled()):null,
            a==null || b==null ? null : points(a.matched(),a.comparable(),b.matched(),b.comparable()),
            a!=null && b!=null && a.waterDays()==days && b.waterDays()==days ? a.waterMl()-b.waterMl():null);
    }

    static Report report(Source data,Draft requested){
        var comparisons=new ArrayList<Comparison>();
        for(int days:new int[]{7,14,28}){
            var boundary=data.today().minusDays(days);
            var current=window(data,boundary,data.today());
            var prior=window(data,boundary.minusDays(days),boundary);
            var changes=new ArrayList<Change>();
            if(!data.limited()) for(var now:current.exercises()) for(var old:prior.exercises()){
                if(now.exercise()!=old.exercise() || now.revision()!=old.revision()) continue;
                changes.add(new Change(now.exercise(),now.revision(),
                    now.peakKg()==null || old.peakKg()==null ? null : now.peakKg().subtract(old.peakKg()),
                    now.sets()-old.sets(),now.reps()==null || old.reps()==null ? null : now.reps()-old.reps()));
            }
            comparisons.add(new Comparison(days,current,prior,changes,difference(current,prior,days,data.limited())));
        }
        var week=comparisons.getFirst();
        var w=week.current();
        var summary=new StringBuilder("Nos últimos sete dias completos, ");
        if(w.trainingDays()==0) summary.append("não há séries concluídas registadas neste plano.");
        else summary.append("há treino registado em %d %s, com %d %s.".formatted(w.trainingDays(),
            w.trainingDays()==1?"dia":"dias",w.sets(),w.sets()==1?"série concluída":"séries concluídas"));
        int delta=w.trainingDays()-week.previous().trainingDays();
        if(!data.limited() && delta!=0 && week.previous().trainingDays()>0 && w.trainingDays()>0)
            summary.append(" A frequência registada passou de %d para %d dias.".formatted(week.previous().trainingDays(),w.trainingDays()));
        if(w.scheduled()!=null) summary.append(" Há registos em %d de %d dias previstos.".formatted(w.attended(),w.scheduled()));
        if(data.limited()) summary.append(" O histórico disponível pode estar incompleto.");
        var n=w.nutrition();
        if(n!=null && n.comparable()>0) summary.append(" Das %d refeições comparáveis, %d coincidem com o plano (%s)."
            .formatted(n.comparable(),n.matched(),n.observedMatch()));
        if(n!=null && n.unknown()>0) summary.append(" Algumas refeições não puderam ser comparadas.");
        if(n!=null && n.waterDays()>0) summary.append(" Registaste %d ml de água em %d %s.".formatted(n.waterMl(),n.waterDays(),n.waterDays()==1?"dia":"dias"));
        if(w.incomplete()>0) summary.append(" Há sessões incompletas. O que te dificultou terminá-las?");
        String draft=switch(requested){
            case NONE -> null;
            case TRAINER -> "Olá! Gostava de rever contigo os meus registos dos últimos sete dias (%d dias com treino registado). Podemos falar sobre a minha rotina?".formatted(w.trainingDays());
            case NUTRITIONIST -> n==null ? null : "Olá! Gostava de rever contigo os registos desta semana (%d refeições registadas). Podemos esclarecer as minhas dúvidas?".formatted(n.entries());
        };
        return new Report(comparisons,summary.toString(),draft);
    }
}
