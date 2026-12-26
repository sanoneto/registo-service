package com.aneto.registo_horas_service.nutrition.diary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SimulatedBillingTest {
    private final UsageLedger ledger=mock(UsageLedger.class);
    private final PlusAccounts accounts=mock(PlusAccounts.class);
    private final DiaryRequests requests=mock(DiaryRequests.class);
    private final LocalDate day=LocalDate.of(2026,12,26);
    private final UUID owner=UUID.randomUUID();
    private final SimulatedBilling billing=new SimulatedBilling(accounts,ledger,requests,new BigDecimal("45"));

    private void rejected(){
        var e=assertThrows(ResponseStatusException.class,()->billing.reserve(owner,UUID.randomUUID(),day));
        assertEquals(429,e.getStatusCode().value());
        verify(ledger,never()).save(any());
    }

    @Test void monthlyBoundary(){
        when(ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(anyString(),eq(day.withDayOfMonth(1)))).thenReturn(150L);
        rejected();
    }

    @Test void globalDailyBoundary(){
        when(ledger.countByUsageDay(day)).thenReturn(200L);
        rejected();
    }

    @Test void lastPermittedReservation(){
        when(ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(anyString(),eq(day.withDayOfMonth(1)))).thenReturn(149L);
        when(ledger.reserved(day.withDayOfMonth(1))).thenReturn(new BigDecimal("44.997075"));
        billing.reserve(owner,UUID.randomUUID(),day);
        verify(ledger).save(argThat(r->r.reservedEur.equals(new BigDecimal("0.002925"))));
    }

    @Test void microEuroAboveCeilingIsDenied(){
        when(ledger.reserved(day.withDayOfMonth(1))).thenReturn(new BigDecimal("44.997076"));
        rejected();
    }

    @Test void consentExpiresAtMonthBoundary(){
        var a=new PlusAccount();
        a.ownerId=owner;
        a.consentAt=day.atStartOfDay(DiaryService.LISBON).toInstant();
        a.cycle=day.withDayOfMonth(1);
        a.active=true;
        when(accounts.findById(owner)).thenReturn(java.util.Optional.of(a));
        assertEquals(a.consentAt,billing.requireConsent(owner,day));
        assertThrows(ResponseStatusException.class,()->billing.requireConsent(owner,day.plusDays(6)));
    }
}
