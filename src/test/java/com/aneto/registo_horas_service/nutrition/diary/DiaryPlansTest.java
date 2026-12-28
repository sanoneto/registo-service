package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.response.*;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.aneto.registo_horas_service.nutrition.diary.DiaryPlans.Slot.*;

class DiaryPlansTest {
    @Test void accessIsCheckedOnEveryRead() {
        var meals = mock(DiaryMeals.class);
        var auth = mock(TrainingExecutionAuthorization.class);
        var service = new DiaryPlans(meals, auth);
        var actor = mock(Authentication.class);
        UUID me = UUID.randomUUID(), id = UUID.randomUUID(), other = UUID.randomUUID();
        when(actor.getName()).thenReturn(me.toString());
        when(meals.activePlans(me)).thenReturn(List.of(id));
        assertTrue(service.available(me, actor, other).isEmpty());
        assertThrows(AccessDeniedException.class, () -> service.available(other,actor,id));
        verifyNoInteractions(auth);
        var dto = mock(PlanoResponseDTO.class);
        when(auth.requirePlanRead(id.toString(), actor)).thenReturn(dto);
        when(dto.getClienteId()).thenReturn(other,me);
        assertTrue(service.available(me,actor,id).isEmpty());
        var content = mock(TrainingPlanResponse.class, RETURNS_DEEP_STUBS);
        when(content.getUserProfile().getMaintenance()).thenReturn(true);
        when(content.getDeterministicPrescription()).thenReturn(null);
        when(auth.requireExecutionSnapshot(dto,actor,false)).thenReturn(content).thenThrow(new AccessDeniedException("expired"));
        assertEquals(DiaryPlans.Goal.MAINTENANCE,service.available(me,actor,id).getFirst().goal());
        assertTrue(service.available(me,actor,id).isEmpty());
        verify(meals,times(4)).activePlans(me);
        verifyNoMoreInteractions(meals);
    }

    @Test void onlyExplicitRestAndCalendarDays() {
        var content = mock(TrainingPlanResponse.class);
        var day = new TrainingDay();
        when(content.getPlan()).thenReturn(List.of(day));
        day.setDay("Dia 1");
        assertEquals(Collections.nCopies(7, UNKNOWN),DiaryPlans.week(content));
        day.setDay("Terça-feira - descanso");
        assertEquals(List.of(EMPTY,REST,EMPTY,EMPTY,EMPTY,EMPTY,EMPTY),DiaryPlans.week(content));
        day.setDay("Quarta-feira");
        day.getExercises().add(mock(com.aneto.registo_horas_service.planos.dto.TrainingExercise.class));
        assertEquals(TRAINING,DiaryPlans.week(content).get(2));
    }
}
