package com.aneto.registo_horas_service.faturas.consulta;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class FiltroFaturasTest {
    @Test
    void aceitaDiaBissextoENormalizaFiltros() {
        var data = LocalDate.of(2024, 2, 29);
        var filtro = new FiltroFaturas(data, data, " Fornecedor ", "PT 123.456.789 ", " Viagens ", "nc", null, " A% ").validar();
        assertEquals(data, filtro.fim());
        assertEquals("123456789", filtro.nif());
        assertEquals("NC", filtro.tipo());
        assertEquals("A%", filtro.pesquisa());
        assertEquals(FiltroFaturas.Estado.CONFIRMADA, filtro.estado());
    }

    @Test
    void recusaFimAnteriorEIntervalosSemLimites() {
        var inicio = LocalDate.of(2025, 1, 1);
        assertThrows(FaturaPedidoException.class, () -> filtro(inicio, inicio.minusDays(1)).validar());
        assertThrows(FaturaPedidoException.class, () -> filtro(inicio, null).validar());
        assertThrows(FaturaPedidoException.class, () -> filtro(inicio, inicio.plusYears(6)).validar());
    }

    private FiltroFaturas filtro(LocalDate inicio, LocalDate fim) {
        return new FiltroFaturas(inicio, fim, null, null, null, null, null, null);
    }
}
