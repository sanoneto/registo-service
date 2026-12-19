package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.Linha;
import java.math.BigDecimal;

final class CamposContabilisticos {
    static final String[] COLUNAS = {"ID", "Data de emissão", "Fornecedor", "País", "NIF", "Categoria", "Tipo",
            "Número", "ATCUD", "Moeda", "Total sem IVA", "IVA documentado", "Total com IVA"};

    private CamposContabilisticos() {}

    static Object[] linha(Linha f) {
        return new Object[]{f.id().toString(), f.data(), f.fornecedor(), f.pais(), f.nif(), f.categoria(), f.tipo(),
                f.numero(), f.atcud(), f.moeda(), f.semIva(), f.iva(), f.comIva()};
    }

    static String decimal(BigDecimal valor) {
        return valor == null ? "" : valor.stripTrailingZeros().toPlainString();
    }
}
