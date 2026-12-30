package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader.Day;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.security.CoachHistory.Source;
import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachHistory.*;

class CoachHistory36Test {
    final LocalDate today=LocalDate.of(2026,6,8);
    final UUID plan=UUID.randomUUID();
    Session session(int ago,int revision,Integer kg,Integer reps){
        Instant at=today.minusDays(ago).atStartOfDay(LISBON).toInstant();
        var set=new SetInput(17L,(long)revision,1,kg==null?null:BigDecimal.valueOf(kg),reps,null,null,null,null,null,null,true,at);
        var details=new Details(null,null,null,Completion.COMPLETE,null,null,
            List.of(new SetRecord(set,null,null,null,null,Set.of())));
        return new Session(UUID.randomUUID(),plan,"v","A",at,today,null,"synthetic",details);
    }
    Source source(List<Session> sessions,List<Day> days){
        return new Source(today,today.minusDays(70),null,"v",Set.of(DayOfWeek.MONDAY),sessions,days,false);
    }

    @Test void lisbonBoundariesComparableLoadsAndNoDoubleAttendance(){
        var data=source(List.of(session(0,1,99,1),session(7,1,30,8),session(7,1,32,7),session(14,1,28,12),
            session(28,2,70,6),session(56,1,29,10),session(57,1,99,9)),null);
        var result=report(data,Draft.NONE);
        assertNull(result.draft());
        assertEquals(List.of(7,14,28),result.comparisons().stream().map(Comparison::days).toList());
        var week=result.comparisons().getFirst();
        assertEquals(1,week.current().trainingDays());
        assertEquals(2,week.current().sets());
        assertEquals(15,week.current().reps());
        assertEquals("100,0%",week.current().attendance());
        assertEquals(new Change(17,1,BigDecimal.valueOf(4),1,3),week.changes().getFirst());
        assertTrue(result.comparisons().get(1).changes().isEmpty());
        assertEquals(1,result.comparisons().getLast().previous().sessions());
        assertNull(week.current().nutrition());
    }

    @Test void missingValuesAreNotZeros(){
        var result=report(source(List.of(session(1,1,null,null)),List.of(
            new Day(today.minusDays(2),3,4,2,1,750L),new Day(today.minusDays(1),0,4,0,0,null))),Draft.NUTRITIONIST);
        var week=result.comparisons().getFirst();
        assertNull(week.current().reps());
        assertEquals(1,week.current().missingLoads());
        assertEquals(new Food(3,8,2,1,1,6,"50,0%",750L,1),week.current().nutrition());
        assertNull(week.previous().nutrition().waterMl());
        assertEquals("sem dados",week.previous().nutrition().observedMatch());
        assertNotNull(result.draft());
    }

    @Test void incompleteScheduleAndNoHistory(){
        var result=report(new Source(today,today.minusDays(3),null,"v",Set.of(),List.of(),null,false),Draft.TRAINER);
        assertNull(result.comparisons().getFirst().current().attendance());
        assertTrue(result.weekly().contains("não há séries"));
        assertNotNull(result.draft());
    }
}
