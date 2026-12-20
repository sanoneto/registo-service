package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class CommercialAccessNoticesTest {
    @ParameterizedTest
    @ValueSource(ints={5,1,0})
    void sendsOnceWithoutChangingCycle(int days) {
        var repo = mock(PlanoRepository.class);
        var channel = mock(PlanoNotificacaoService.class);
        var job = new CommercialAccessNotices(repo,channel,new TransactionTemplate(mock(PlatformTransactionManager.class)));
        var due = mock(PlanoRepository.AccessNotice.class);
        var plan = new Plano();
        var coach = UUID.randomUUID();
        plan.setId(UUID.randomUUID());
        plan.setEspecialista(coach.toString());
        plan.setDataFim(LocalDate.of(2026,1,1));
        var end = Instant.parse("2026-07-14T23:30:00Z");
        when(due.getExpiry()).thenReturn(end);
        when(due.getPlanId()).thenReturn(plan.getId());
        when(due.getDaysBefore()).thenReturn(days);
        when(repo.dueAccessNotices()).thenReturn(List.of(due));
        when(repo.findById(plan.getId())).thenReturn(Optional.of(plan));
        when(repo.notificationUsername(coach)).thenReturn(Optional.of("coach"));
        when(repo.claimNotice(plan.getId(),end,days)).thenReturn(1,0);
        job.dispatch();
        job.dispatch();
        var message = org.mockito.ArgumentCaptor.forClass(Plano.class);
        if(days==0) verify(channel).notificarAcessoExpirado(message.capture());
        else verify(channel).notificarPlanoPrestesATerminar(message.capture(),eq((long)days));
        verifyNoMoreInteractions(channel);
        assertEquals("coach",message.getValue().getEspecialista());
        assertEquals(LocalDate.of(2026,7,15),message.getValue().getDataFim());
        assertEquals(LocalDate.of(2026,1,1),plan.getDataFim());
        assertEquals(coach.toString(),plan.getEspecialista());
    }
}
