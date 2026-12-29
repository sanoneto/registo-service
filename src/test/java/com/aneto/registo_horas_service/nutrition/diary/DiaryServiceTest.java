package com.aneto.registo_horas_service.nutrition.diary;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.springframework.web.server.ResponseStatusException;

class DiaryServiceTest {
    private final DiaryMeals meals=mock(DiaryMeals.class);
    private final WaterLogs logs=mock(WaterLogs.class);
    private final DiaryRequests requests=mock(DiaryRequests.class);
    private final SimulatedBilling billing=mock(SimulatedBilling.class);
    private final DiaryService service=new DiaryService(meals,billing,new SimulatedFoodProvider(),logs,requests,mock(DiaryCatalog.class));
    private final UUID owner=UUID.randomUUID();

    @Test void springChangeUsesLisbonMidnights(){
        var d=LocalDate.of(2026,3,29);
        service.period(owner,d,1);
        verify(meals).workouts(owner.toString(),Instant.parse("2026-03-29T00:00:00Z"),Instant.parse("2026-03-29T23:00:00Z"));
    }

    @Test void ownerIsRequiredForEveryDelete(){
        var id=UUID.randomUUID();
        assertThrows(ResponseStatusException.class,()->service.remove(owner,id,0));
        assertThrows(ResponseStatusException.class,()->service.removeWater(owner,id,0));
        verify(meals).findByOwnerIdAndId(owner,id);
        verify(logs).findByOwnerIdAndId(owner,id);
        verify(meals,never()).delete(any());
        verify(logs,never()).delete(any());
    }

    @Test void quotaRejectsBeforeSaving(){
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS)).when(billing).reserve(eq(owner),any(),any());
        var failure=assertThrows(ResponseStatusException.class,()->service.mock(owner,UUID.randomUUID()));
        assertEquals(429,failure.getStatusCode().value());
        verify(requests,never()).save(any());
    }
}
