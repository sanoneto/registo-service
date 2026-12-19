package com.aneto.registo_horas_service.faturas.dto;

import com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa;

import java.util.UUID;

public record MembroEmpresaResponse(UUID userPublicId, PapelEmpresa papel, boolean ativo) {
}
