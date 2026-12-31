package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.service.NutritionService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="coach.local.enabled",havingValue="true")
public class CoachDiaryReader {
    private final Optional<DiaryController> gate;
    private final DiaryMeals meals;
    private final WaterLogs logs;
    private final NutritionService nutrition;

    CoachDiaryReader(Optional<DiaryController> gate, DiaryMeals meals, WaterLogs logs, NutritionService nutrition){
        this.gate=gate;
        this.meals=meals;
        this.logs=logs;
        this.nutrition=nutrition;
    }

    public record Day(LocalDate date,int entries,int planned,int comparable,int matched,Long waterMl) {}
    public static Set<DayOfWeek> scheduled(TrainingPlanResponse plan){
        var slots=DiaryPlans.week(plan);
        if(slots.contains(DiaryPlans.Slot.UNKNOWN)) return Set.of();
        var days=EnumSet.noneOf(DayOfWeek.class);
        for(var day:DayOfWeek.values()) if(slots.get(day.ordinal())==DiaryPlans.Slot.TRAINING) days.add(day);
        return Set.copyOf(days);
    }

    public boolean allowed(Authentication actor){
        if(gate.isEmpty()) return false;
        try {
            var controller=gate.get();
            controller.access(actor);
            return !controller.freePilotEnabled() || "active".equals(controller.quota(actor).state());
        }
        catch(ResponseStatusException denied){
            if(denied.getStatusCode().value()==403) return false;
            throw denied;
        }
    }

    @Transactional(readOnly=true)
    public List<Day> read(Authentication actor,UUID planId,LocalDate from,LocalDate until){
        if(!allowed(actor)) throw new org.springframework.security.access.AccessDeniedException("Diary unavailable");
        UUID owner=UUID.fromString(actor.getName());
        var records=meals.findByOwnerIdAndDayBetweenOrderByDay(owner,from,until);
        var water=logs.findByOwnerIdAndDayBetweenOrderByDay(owner,from,until);
        var view=nutrition.view(planId,actor);
        if(view.edit()) throw new org.springframework.security.access.AccessDeniedException("Client view required");
        var published=meals.activePlans(owner).equals(List.of(planId))
            ? view.revisions().stream().filter(r->"PUBLISHED".equals(r.status())).toList()
            : List.<NutritionService.Revision>of();
        var result=new ArrayList<Day>();
        for(var day=from;!day.isAfter(until);day=day.plusDays(1)){
            var date=day;
            var start=date.atStartOfDay(DiaryService.LISBON).toInstant();
            var end=date.plusDays(1).atStartOfDay(DiaryService.LISBON).toInstant();
            // The diary has no time of consumption. Never infer the applicable revision on a change day.
            boolean changed=published.stream().anyMatch(r->r.recordedAt().isAfter(start) && r.recordedAt().isBefore(end));
            var revision=published.stream().filter(r->!r.recordedAt().isAfter(start))
                .max(Comparator.comparingInt(NutritionService.Revision::version));
            var targets=changed ? List.<NutritionService.Meal>of() :
                revision.map(r->r.result().draft().meals()).orElse(List.of());
            var entries=records.stream().filter(m->owner.equals(m.ownerId) && date.equals(m.day)).toList();
            var drinks=water.stream().filter(w->owner.equals(w.ownerId) && date.equals(w.day)).toList();
            result.add(compare(date,targets,entries,drinks.isEmpty()?null:drinks.stream().mapToLong(w->w.ml).sum()));
        }
        return List.copyOf(result);
    }

    static Day compare(LocalDate date,List<NutritionService.Meal> targets,List<DiaryMeal> entries,Long water){
        int known=0, matched=0;
        for(var target:targets){
            String name=target.name();
            if(name==null || !DiaryService.SLOTS.contains(name) || name.equals("Outros") ||
                targets.stream().filter(t->name.equals(t.name())).count()!=1 ||
                target.portions()==null || target.portions().isEmpty()) continue;
            var observed=entries.stream().filter(e->name.equals(e.slot)).toList();
            if(observed.size()!=1) continue;
            var items=observed.getFirst().items;
            if(items==null || items.isEmpty() || items.stream().anyMatch(i->i.food()==null ||
                i.grams()==null || i.grams().signum()<=0)) continue;
            // Both catalogues use FDC identifiers. Sum split portions before comparing grams.
            var expected=new TreeMap<Integer,BigDecimal>();
            var actual=new TreeMap<Integer,BigDecimal>();
            target.portions().forEach(p->expected.merge(p.id(),BigDecimal.valueOf(p.grams()),BigDecimal::add));
            items.forEach(i->actual.merge(i.food().id(),i.grams(),BigDecimal::add));
            known++;
            if(expected.keySet().equals(actual.keySet()) &&
                expected.entrySet().stream().allMatch(e->e.getValue().compareTo(actual.get(e.getKey()))==0)) matched++;
        }
        return new Day(date,entries.size(),targets.size(),known,matched,water);
    }
}
