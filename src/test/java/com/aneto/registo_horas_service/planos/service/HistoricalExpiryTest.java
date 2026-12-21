package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.mapper.PlanoMapper;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class HistoricalExpiryTest {
    private Plano ending(LocalDate date) {
        Plano p = new Plano();
        p.setId(UUID.randomUUID());
        p.setDataFim(date);
        return p;
    }

    @Test void historicalNoticesExcludeBillingAndMissingDates() {
        var repo = mock(PlanoRepository.class);
        var notices = mock(PlanoNotificacaoService.class);
        var today = LocalDate.now();
        var five = ending(today.plusDays(5));
        var one = ending(today.plusDays(1));
        var past = ending(today.minusDays(1));
        var linked = ending(today.minusDays(1));
        when(repo.findAll()).thenReturn(List.of(five, one, past, linked, ending(null), ending(today.plusDays(6))));
        when(repo.linkedPlans()).thenReturn(Set.of(linked.getId()));
        new PlanoServiceImpl(repo, mock(PlanoMapper.class), notices, mock(EntityManager.class)).verificarPlanosMensais();
        verify(notices).notificarPlanoPrestesATerminar(five, 5L);
        verify(notices).notificarPlanoPrestesATerminar(one, 1L);
        verify(notices).notificarPlanoFechado(past);
        verifyNoMoreInteractions(notices);
        assertTrue(past.isFechado());
        assertFalse(linked.isFechado());
    }
}
