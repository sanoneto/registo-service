package com.aneto.registo_horas_service.faturas.exportacao;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

final class RelatorioCsv {
    void escrever(LoteContabilistico dados, OutputStream saida) throws IOException {
        var writer = new BufferedWriter(new OutputStreamWriter(saida, StandardCharsets.UTF_8));
        var opcoes = dados.csv();
        if (opcoes.bom()) writer.write('\ufeff');
        if (opcoes.cabecalho()) linha(writer, opcoes, (Object[]) CamposContabilisticos.COLUNAS);
        for (var item : dados.itens()) linha(writer, opcoes, CamposContabilisticos.linha(item.fatura()));
        writer.flush();
    }

    private void linha(Writer writer, OpcoesCsv opcoes, Object[] campos) throws IOException {
        for (int i = 0; i < campos.length; i++) {
            if (i != 0) writer.write(opcoes.separador().valor);
            Object campo = campos[i];
            if (campo instanceof BigDecimal numero) {
                String valor = CamposContabilisticos.decimal(numero);
                writer.write(opcoes.decimal() == OpcoesCsv.Decimal.VIRGULA ? valor.replace('.', ',') : valor);
            } else {
                String valor = campo == null ? "" : proteger(campo.toString());
                writer.write('"');
                writer.write(valor.replace("\"", "\"\""));
                writer.write('"');
            }
        }
        writer.write("\r\n");
    }

    static String proteger(String valor) {
        // A proteção vale também quando a fórmula surge após espaços ou caracteres de controlo.
        int primeiro = valor.codePoints()
                .dropWhile(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)
                        || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)
                .findFirst().orElse(0);
        if ("=+-@＝＋－＠".indexOf(primeiro) >= 0 || valor.startsWith("\t") || valor.startsWith("\r") || valor.startsWith("\n")) {
            return "'" + valor;
        }
        return valor;
    }
}
