package com.aneto.registo_horas_service.faturas.modelos;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Set;

import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.*;

public enum PapelEmpresa {
    PROPRIETARIO(Set.of(CONSULTAR, VALIDAR, EXPORTAR, ENVIAR, GERIR_MEMBROS)),
    GESTOR(Set.of(CONSULTAR, VALIDAR, EXPORTAR, ENVIAR)),
    OPERADOR(Set.of(CONSULTAR, VALIDAR)),
    LEITOR(Set.of(CONSULTAR));

    private final Set<PermissaoEmpresa> permissoes;

    PapelEmpresa(Set<PermissaoEmpresa> permissoes) {
        this.permissoes = permissoes;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static PapelEmpresa deCodigo(String codigo) {
        return PapelEmpresa.valueOf(codigo);
    }

    public Set<PermissaoEmpresa> permissoes() {
        return permissoes;
    }
}
