package com.aneto.registo_horas_service.registoHoras.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record DespesaItemDto(
        @NotBlank String id,
        @NotBlank String descricao,
        @NotBlank String categoria,
        @NotNull BigDecimal valor,
        @NotNull Boolean pago,
        String dataVencimento
) {}