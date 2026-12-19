package com.aneto.registo_horas_service.faturas.dto;

import com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa;
import com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa;

import java.util.Set;
import java.util.UUID;

public record EmpresaResponse(UUID id, String denominacao, String nif, PapelEmpresa papel,
                              Set<PermissaoEmpresa> permissoes, boolean subscricaoNecessaria) {
    public EmpresaResponse(UUID id, String denominacao, String nif, PapelEmpresa papel, Set<PermissaoEmpresa> permissoes) {
        this(id, denominacao, nif, papel, permissoes, false);
    }
}
