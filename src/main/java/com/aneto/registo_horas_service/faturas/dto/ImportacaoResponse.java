package com.aneto.registo_horas_service.faturas.dto;

import com.aneto.registo_horas_service.faturas.modelos.ImportacaoFatura.Estado;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ImportacaoResponse(UUID id, Estado estado, UUID faturaId, Instant criadaEm,
                                ExtracaoFiscal extracao, List<Documento> documentos) {
    public record Documento(UUID id, String tipo, int paginas, boolean arquivado) {}
}
