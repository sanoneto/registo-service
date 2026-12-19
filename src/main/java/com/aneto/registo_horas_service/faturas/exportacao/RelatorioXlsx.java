package com.aneto.registo_horas_service.faturas.exportacao;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

final class RelatorioXlsx {
    void escrever(LoteContabilistico dados, OutputStream saida) throws IOException {
        SXSSFWorkbook livro = new SXSSFWorkbook(45);
        livro.setCompressTempFiles(true);
        try (livro) {
            var estiloData = livro.createCellStyle();
            estiloData.setDataFormat(livro.createDataFormat().getFormat("dd/mm/yyyy"));
            var estiloValor = livro.createCellStyle();
            estiloValor.setDataFormat(livro.createDataFormat().getFormat("#,##0.00##;[Red]-#,##0.00##"));
            var fonte = livro.createFont();
            fonte.setBold(true);
            fonte.setColor(IndexedColors.WHITE.getIndex());
            var estiloCabecalho = livro.createCellStyle();
            estiloCabecalho.setFont(fonte);
            estiloCabecalho.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
            estiloCabecalho.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var estilos = new Estilos(estiloData, estiloValor, estiloCabecalho);
            var tot = dados.totais();

            Sheet resumo = folha(livro, "Resumo", 22, 38, 17, 18, 19, 18);
            linha(resumo, 0, estilos, true, "Empresa", dados.empresa());
            linha(resumo, 1, estilos, false, "NIF", dados.nifEmpresa());
            linha(resumo, 2, estilos, false, "Período", dados.inicio(), dados.fim());
            linha(resumo, 3, estilos, false, "Gerado em", dados.geracao().atZone(ZoneId.of("Europe/Lisbon")).toString());
            linha(resumo, 4, estilos, false, "Valores com mais de 15 dígitos significativos são apresentados como texto exato.");
            linha(resumo, 6, estilos, true, "Moeda", "Faturas", "Total sem IVA", "IVA documentado", "Total com IVA");
            int n = 7;
            for (var t : tot.moedas()) linha(resumo, n++, estilos, false, t.moeda(), t.faturas(), t.semIva(), t.iva(), t.comIva());

            Sheet faturas = folha(livro, "Faturas", 37, 17, 30, 12, 18, 22, 11, 24, 22, 11, 16, 16, 16);
            linha(faturas, 0, estilos, true, (Object[]) CamposContabilisticos.COLUNAS);
            n = 1;
            for (var item : dados.itens()) linha(faturas, n++, estilos, false, CamposContabilisticos.linha(item.fatura()));
            faturas.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, n - 1, 0, CamposContabilisticos.COLUNAS.length - 1));

            Sheet iva = folha(livro, "IVA", 12, 16, 24, 14, 18, 18);
            linha(iva, 0, estilos, true, "Moeda", "Região", "Regime", "Taxa (%)", "Base", "IVA documentado");
            n = 1;
            for (var t : tot.discriminacao()) {
                var i = t.parcela();
                linha(iva, n++, estilos, false, t.moeda(), i.regiao(), i.regime(), i.taxa(), i.base(), i.imposto());
            }

            escreverGrupos(livro, estilos, dados, true);
            escreverGrupos(livro, estilos, dados, false);
            livro.write(saida);
        } finally {
            // Também elimina as folhas temporárias se a gravação falhar.
            livro.dispose();
        }
    }

    private void escreverGrupos(Workbook livro, Estilos estilos, LoteContabilistico dados, boolean fornecedores) {
        Sheet grupos = folha(livro, fornecedores ? "Fornecedores" : "Categorias", 12, 23, 30, 12, 18, 19, 18);
        linha(grupos, 0, estilos, true, "Moeda", "Chave", fornecedores ? "Fornecedor" : "Categoria",
                "Faturas", "Total sem IVA", "IVA documentado", "Total com IVA");
        int n = 1;
        for (var g : dados.agrupar(fornecedores)) {
            linha(grupos, n++, estilos, false, g.moeda(), g.chave(), g.designacao(), g.quantidade(), g.semIva(), g.iva(), g.total());
        }
    }

    private Sheet folha(Workbook livro, String nome, int... larguras) {
        Sheet folha = livro.createSheet(nome);
        folha.createFreezePane(0, 1);
        for (int i = 0; i < larguras.length; i++) folha.setColumnWidth(i, larguras[i] * 256);
        return folha;
    }

    private record Estilos(CellStyle data, CellStyle valor, CellStyle cabecalho) {}

    private void linha(Sheet folha, int numero, Estilos estilos, boolean cabecalho, Object... dados) {
        Row linha = folha.createRow(numero);
        for (int i = 0; i < dados.length; i++) {
            Object dado = dados[i];
            Cell celula = linha.createCell(i);
            if (dado instanceof LocalDate data) {
                celula.setCellValue(data);
                celula.setCellStyle(estilos.data());
            } else if (dado instanceof BigDecimal valor) {
                if (valor.stripTrailingZeros().precision() <= 15) {
                    celula.setCellValue(valor.doubleValue());
                    celula.setCellStyle(estilos.valor());
                } else {
                    celula.setCellValue(valor.toPlainString());
                }
            } else if (dado instanceof Number n) {
                celula.setCellValue(n.doubleValue());
            } else if (dado != null) {
                // O POI grava STRING mesmo quando o texto começa por '='.
                celula.setCellValue(dado.toString());
            }
            if (cabecalho) celula.setCellStyle(estilos.cabecalho());
        }
    }
}
