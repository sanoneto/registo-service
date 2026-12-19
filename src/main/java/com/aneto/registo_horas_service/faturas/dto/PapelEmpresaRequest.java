package com.aneto.registo_horas_service.faturas.dto;

import com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa;
import jakarta.validation.constraints.NotNull;

public record PapelEmpresaRequest(@NotNull PapelEmpresa papel) {
}
