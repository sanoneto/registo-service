package com.aneto.registo_horas_service.faturas.consulta;

import org.springframework.data.domain.Sort;

public enum OrdemFaturas {
    DATA_DESC("dataEmissao", Sort.Direction.DESC), DATA_ASC("dataEmissao", Sort.Direction.ASC),
    NUMERO_ASC("numeroNormalizado", Sort.Direction.ASC), NUMERO_DESC("numeroNormalizado", Sort.Direction.DESC),
    FORNECEDOR_ASC("nomeEmitente", Sort.Direction.ASC), FORNECEDOR_DESC("nomeEmitente", Sort.Direction.DESC),
    TOTAL_ASC("total", Sort.Direction.ASC), TOTAL_DESC("total", Sort.Direction.DESC);

    private final String campo;
    private final Sort.Direction direcao;

    OrdemFaturas(String campo, Sort.Direction direcao) {
        this.campo = campo;
        this.direcao = direcao;
    }

    public Sort sort() {
        Sort base = Sort.by(direcao, campo);
        if ("total".equals(campo)) base = Sort.by("moeda").and(base);
        return base.and(Sort.by("id"));
    }
}
