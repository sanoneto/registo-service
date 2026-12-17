package com.aneto.registo_horas_service.faturas.dto;

import java.util.List;
import java.util.Map;

public record ExtracaoFiscal(List<Fonte> fontes, List<String> avisos) {
    public record Fonte(String origem, Map<String, String> campos, List<FaturaFiscal.ParcelaIva> parcelas) {}
}
