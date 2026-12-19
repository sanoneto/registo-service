package com.aneto.registo_horas_service.faturas.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CriarEmpresaRequest(
        @NotBlank @Size(max = 200) String denominacao,
        @NotBlank @Pattern(regexp = "[0-9]{9}") String nif
) {}
