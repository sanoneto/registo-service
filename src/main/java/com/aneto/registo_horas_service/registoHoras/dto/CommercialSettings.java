package com.aneto.registo_horas_service.registoHoras.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record CommercialSettings(
        Long revision,
        @NotNull @Size(max = 1000) List<@NotBlank @Size(max = 120) String> clients,
        @NotNull @Size(max = 3000) List<@NotNull @Valid Terms> terms) {
    public record Terms(@NotBlank @Size(max = 255) String project,
                        @NotNull @Size(max = 120) String client,
                        @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal cost,
                        boolean billable) {}
}
