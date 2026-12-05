package com.aneto.registo_horas_service.registoHoras.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record ReceitaItemDto(
        @NotBlank String id,
        @NotBlank String descricao,
        @NotNull BigDecimal valor
) {}