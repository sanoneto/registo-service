package com.aneto.registo_horas_service.registoHoras.dto.response;

import com.aneto.registo_horas_service.registoHoras.dto.DespesaItemDto;
import com.aneto.registo_horas_service.registoHoras.dto.ReceitaItemDto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrcamentoMensalResponse(
        Integer schemaVersion,
        String userKey,
        String mesReferencia,
        List<ReceitaItemDto> receitas,
        List<DespesaItemDto> despesas,
        BigDecimal metaPoupanca,
        Instant updatedAt
) {}