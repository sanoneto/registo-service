package com.aneto.registo_horas_service.registoHoras.dto.request;


import com.aneto.registo_horas_service.registoHoras.dto.DespesaItemDto;
import com.aneto.registo_horas_service.registoHoras.dto.ReceitaItemDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrcamentoMensalUpsertRequest(
        Integer schemaVersion,
        @Pattern(regexp = "^\\d{4}-\\d{2}$", message = "mesReferencia deve seguir o formato YYYY-MM")
        String mesReferencia,
        @NotNull BigDecimal metaPoupanca,
        Instant updatedAt,
        @NotNull @Valid List<ReceitaItemDto> receitas,
        @NotNull @Valid List<DespesaItemDto> despesas
) {}