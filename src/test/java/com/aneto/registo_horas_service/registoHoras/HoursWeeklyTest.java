package com.aneto.registo_horas_service.registoHoras;

import com.aneto.registo_horas_service.registoHoras.models.RegistosHoras;
import com.aneto.registo_horas_service.registoHoras.repository.RegistroHorasRepository;
import com.aneto.registo_horas_service.registoHoras.service.impl.RegistosHorasServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HoursWeeklyTest {
    @Test void weeklyEntriesBelongToPrincipal() {
        var repo = mock(RegistroHorasRepository.class);
        var mapper = mock(com.aneto.registo_horas_service.registoHoras.mapper.RequestMapper.class);
        var service = new RegistosHorasServiceImpl(repo, null, mapper, null, null);
        var monday = java.time.LocalDate.of(2026, 12, 14);
        var rows = List.of(monday, monday.plusDays(1)).stream().map(date ->
                new com.aneto.registo_horas_service.registoHoras.dto.request.RegisterRequest(
                        "Ana", "A", date, java.time.LocalTime.of(9, 0), java.time.LocalTime.of(17, 0),
                        null, "Teste")).toList();
        when(mapper.mapToRegisterHoras(any())).thenAnswer(call -> RegistosHoras.builder()
                .horaEntrada(java.time.LocalTime.of(9, 0)).horaSaida(java.time.LocalTime.of(17, 0)).build());
        service.submitWeek(rows, "owner");
        verify(repo, times(2)).save(argThat(row -> "owner".equals(row.getUserName()) && row.getHorasTrabalhadas() == 8));
    }
    @Test void duplicateDaysFailBeforeAnyWrite() {
        var repo = mock(RegistroHorasRepository.class);
        var service = new RegistosHorasServiceImpl(repo, null, null, null, null);
        var entry = new com.aneto.registo_horas_service.registoHoras.dto.request.RegisterRequest(
                "Ana", "A", java.time.LocalDate.of(2026, 12, 14), java.time.LocalTime.of(9, 0),
                java.time.LocalTime.of(17, 0), null, "Teste");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.submitWeek(List.of(entry, entry), "Ana"));
        verifyNoInteractions(repo);
    }
}
