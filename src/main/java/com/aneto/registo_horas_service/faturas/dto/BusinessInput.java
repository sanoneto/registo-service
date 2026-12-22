package com.aneto.registo_horas_service.faturas.dto;

import com.aneto.registo_horas_service.faturas.modelos.BusinessEntry.Kind;
import jakarta.validation.constraints.*;
import java.util.UUID;
import java.time.LocalDate;

public record BusinessInput(@NotNull Kind kind, @NotBlank @Size(max=160) String title,
        @NotNull LocalDate date, @Min(0) int quantity, UUID parentId, UUID memberId) {}
