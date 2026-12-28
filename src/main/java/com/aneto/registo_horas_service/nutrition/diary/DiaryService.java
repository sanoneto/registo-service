package com.aneto.registo_horas_service.nutrition.diary;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static com.aneto.registo_horas_service.nutrition.diary.DiaryCatalog.*;

@Service
@Transactional
@RequiredArgsConstructor
class DiaryService {
    static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    static final List<String> SLOTS = List.of("Pequeno-almoço","Almoço","Lanche","Jantar","Outros");
    private final DiaryMeals meals;
    private final SimulatedBilling billing;
    private final SimulatedFoodProvider provider;
    public SimulatedBilling.Status plus(UUID owner){return billing.status(owner);}
    public SimulatedBilling.Status change(UUID owner,SimulatedBilling.Change command){return billing.change(owner,command);}
    private final WaterLogs logs;
    record Water(UUID id,LocalDate day,int ml,Long revision) {}
    record Analysis(Instant createdAt,String provider,boolean confirmed) {}
    record Archive(List<Meal> meals,List<Water> water,SimulatedBilling.Status plus,List<Analysis> analyses) {}

    private Water water(WaterLog entry){
        return new Water(entry.id,entry.day,entry.ml,entry.revision);
    }

    private WaterLog findWater(UUID owner,UUID id,Long revision){
        var entry=logs.findByOwnerIdAndId(owner,id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!entry.revision.equals(revision)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return entry;
    }

    public Water drink(UUID owner, Water input){
        if(input.day()==null || input.day().isAfter(LocalDate.now(LISBON)) || input.ml()<1 || input.ml()>5000)
            throw new IllegalArgumentException();
        var entry=input.id()==null ? new WaterLog() : findWater(owner,input.id(),input.revision());
        if(entry.id==null) entry.id=UUID.randomUUID();
        entry.ownerId=owner;
        entry.day=input.day();
        entry.ml=input.ml();
        return water(logs.saveAndFlush(entry));
    }

    public void removeWater(UUID owner,UUID id,long revision){
        logs.delete(findWater(owner,id,revision));
    }
    private final DiaryRequests requests;
    private final DiaryCatalog catalog;
    record Command(LocalDate day,String slot,Long revision,List<Portion> items,UUID analysisId,boolean confirmed) {}
    record Meal(UUID id,LocalDate day,String slot,long revision,List<Item> items,Total total) {}
    record Period(List<Meal> meals,Total total,List<Instant> workouts,List<Water> water,long ml) {}
    record Suggestion(UUID id,String provider,String confidence,int foodId,int grams,boolean confirmed) {}

    private Meal view(DiaryMeal meal){
        return new Meal(meal.id,meal.day,meal.slot,meal.revision,meal.items,total(meal.items));
    }

    @Transactional(readOnly=true)
    public Period period(UUID owner,LocalDate from,int days){
        return period(owner,from,days,true);
    }

    @Transactional(readOnly=true)
    public Period period(UUID owner,LocalDate from,int days,boolean includeWorkouts){
        if(days != 1 && days != 7) throw new IllegalArgumentException();
        var end = from.plusDays(days);
        var entries = meals.findByOwnerIdAndDayBetweenOrderByDay(owner,from,end.minusDays(1));
        List<Instant> training = includeWorkouts ? meals.workouts(owner.toString(),from.atStartOfDay(LISBON).toInstant(),
                end.atStartOfDay(LISBON).toInstant()) : List.of();
        var water=logs.findByOwnerIdAndDayBetweenOrderByDay(owner,from,end.minusDays(1)).stream().map(this::water).toList();
        return new Period(entries.stream().map(this::view).toList(),
                total(entries.stream().flatMap(m->m.items.stream()).toList()),training,water,water.stream().mapToLong(Water::ml).sum());
    }

    @Transactional(readOnly=true)
    public Archive export(UUID owner){
        return new Archive(meals.findByOwnerIdOrderByDay(owner).stream().map(this::view).toList(),
                logs.findByOwnerIdOrderByDay(owner).stream().map(this::water).toList(),billing.status(owner),
                requests.findByOwnerIdOrderByCreatedAt(owner).stream()
                        .map(r->new Analysis(r.createdAt,r.provider,r.confirmed)).toList());
    }

    private DiaryMeal existing(UUID owner,UUID id,Long version){
        var m = meals.findByOwnerIdAndId(owner,id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!m.revision.equals(version)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return m;
    }

    public Meal save(UUID owner,UUID id,Command command){
        if(command.day()==null || command.day().isAfter(LocalDate.now(LISBON)) || command.slot()==null
                || !SLOTS.contains(command.slot()) || command.items()==null || command.items().isEmpty()
                || command.items().size()>40) throw new IllegalArgumentException();
        var m = id==null ? new DiaryMeal() : existing(owner,id,command.revision());
        if(id==null){
            m.id=UUID.randomUUID();
            m.ownerId=owner;
        }
        if(command.analysisId()!=null){
            if(!command.confirmed()) throw new IllegalArgumentException();
            requests.lockQuota();
            var consent=billing.requireConsent(owner,LocalDate.now(LISBON));
            var request = requests.findByOwnerIdAndId(owner,command.analysisId())
                    .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
            if(request.confirmed || request.createdAt.isBefore(consent)) throw new ResponseStatusException(HttpStatus.CONFLICT);
            request.confirmed=true;
        }
        m.day=command.day();
        m.slot=command.slot();
        m.items=command.items().stream().map(catalog::snapshot).toList();
        return view(meals.saveAndFlush(m));
    }

    public void remove(UUID owner,UUID id,long revision){
        meals.delete(existing(owner,id,revision));
    }

    public void erase(UUID owner){
        requests.lockQuota();
        logs.deleteByOwnerId(owner);
        meals.deleteByOwnerId(owner);
        requests.deleteByOwnerId(owner);
        billing.erase(owner);
    }

    public Suggestion mock(UUID owner,UUID key){
        requests.lockQuota();
        var now=Instant.now();
        var day=now.atZone(LISBON).toLocalDate();
        var consent=billing.requireConsent(owner,day);
        var req=requests.findByOwnerIdAndRequestKey(owner,key).orElseGet(()->{
            billing.reserve(owner,key,day);
            var r=new DiaryRequest();
            r.id=UUID.randomUUID();
            r.ownerId=owner;
            r.requestKey=key;
            r.createdAt=now;
            return requests.save(r);
        });
        if(req.createdAt.isBefore(consent)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return provider.result(req);
    }
}
