package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.consulta.FiltroFaturas;
import com.aneto.registo_horas_service.faturas.consulta.OrdemFaturas;
import java.util.List;
import java.util.UUID;

public record PedidoExportacao(FormatoExportacao formato, FiltroFaturas filtro, OrdemFaturas ordem,
                                List<UUID> faturas, OpcoesCsv csv) {
}
