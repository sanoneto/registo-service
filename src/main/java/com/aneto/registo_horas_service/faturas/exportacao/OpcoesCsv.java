package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;

public record OpcoesCsv(Separador separador, Decimal decimal, Boolean cabecalho, Boolean bom) {
    public enum Separador {
        PONTO_VIRGULA(';'), VIRGULA(','), TABULACAO('\t');
        public final char valor;
        Separador(char valor) { this.valor = valor; }
    }
    public enum Decimal { PONTO, VIRGULA }

    public static OpcoesCsv normalizar(OpcoesCsv pedido) {
        Separador sep = pedido == null || pedido.separador() == null ? Separador.PONTO_VIRGULA : pedido.separador();
        Decimal dec = pedido == null || pedido.decimal() == null ? Decimal.PONTO : pedido.decimal();
        if (sep == Separador.VIRGULA && dec == Decimal.VIRGULA) {
            throw FaturaPedidoException.invalido("Escolha separadores de campo e decimal distintos.");
        }
        return new OpcoesCsv(sep, dec, pedido == null || !Boolean.FALSE.equals(pedido.cabecalho()),
                pedido != null && Boolean.TRUE.equals(pedido.bom()));
    }
}
