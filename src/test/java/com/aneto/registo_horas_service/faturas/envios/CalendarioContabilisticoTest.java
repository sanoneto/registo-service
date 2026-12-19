package com.aneto.registo_horas_service.faturas.envios;

import org.junit.jupiter.api.Test;
import java.time.*;
import static com.aneto.registo_horas_service.faturas.envios.CalendarioContabilistico.Periodicidade.*;
import static org.junit.jupiter.api.Assertions.*;

class CalendarioContabilisticoTest {
    @Test
    void fechaAnoTrimestreEMesBissexto() {
        var janeiro = Instant.parse("2025-01-15T00:00:00Z");
        var ano = CalendarioContabilistico.periodoFechado(ANUAL, janeiro, 12);
        assertEquals(LocalDate.of(2024, 1, 1), ano.inicio());
        assertEquals(LocalDate.of(2024, 12, 31), ano.fim());
        assertEquals(LocalDate.of(2025, 1, 12), ano.diaPrevisto());
        var trimestre = CalendarioContabilistico.periodoFechado(TRIMESTRAL, janeiro, 12);
        assertEquals(LocalDate.of(2024, 10, 1), trimestre.inicio());
        assertEquals(ano.fim(), trimestre.fim());
        var fevereiro = CalendarioContabilistico.periodoFechado(MENSAL, Instant.parse("2024-03-01T00:00:00Z"), 1);
        assertEquals(LocalDate.of(2024, 2, 29), fevereiro.fim());
        assertEquals(LocalDate.of(2024, 2, 29),
                CalendarioContabilistico.periodoFechado(MENSAL, Instant.parse("2024-02-25T00:00:00Z"), 31).diaPrevisto());
        assertNull(CalendarioContabilistico.periodoFechado(MANUAL, janeiro, 1));
    }

    @Test
    void fechaAMeiaNoiteLisboaQuandoAindaEDiaAnteriorEmUtc() {
        var fim = LocalDate.of(2024, 3, 31);
        var fecho = Instant.parse("2024-03-31T23:00:00Z");
        assertFalse(CalendarioContabilistico.registoPosterior(fecho.minusSeconds(1), fim));
        assertTrue(CalendarioContabilistico.registoPosterior(fecho, fim));
        assertEquals(fim, CalendarioContabilistico.periodoFechado(TRIMESTRAL, fecho, 1).fim());
        assertEquals(LocalDate.of(2023, 12, 31),
                CalendarioContabilistico.periodoFechado(TRIMESTRAL, fecho.minusSeconds(1), 1).fim());
    }
}
