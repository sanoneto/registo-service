package com.aneto.registo_horas_service.faturas.exportacao;

import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.ScratchFile;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

final class RelatorioPdf {
    void escrever(LoteContabilistico dados, OutputStream saida) throws IOException {
        try (PDDocument pdf = new PDDocument(() -> new ScratchFile(MemoryUsageSetting.setupMixed(4L << 20, 64L << 20)))) {
            pdf.getDocumentInformation().setTitle("Relatório contabilístico de faturas");
            var fonte = fonte(pdf);
            try (Pagina pagina = new Pagina(pdf, fonte, dados.empresa())) {
                pagina.titulo("Relatório contabilístico de faturas");
                pagina.linha(dados.empresa() + "   |   NIF " + dados.nifEmpresa());
                pagina.linha("Período: " + dados.inicio() + " a " + dados.fim());
                pagina.linha("Gerado em " + DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm z")
                        .withZone(ZoneId.of("Europe/Lisbon")).format(dados.geracao()));
                var totais = dados.totais();

                pagina.titulo("Totais por moeda");
                for (var t : totais.moedas()) pagina.linha(t.moeda() + "  |  " + t.faturas() + " documentos  |  Sem IVA " +
                        dec(t.semIva()) + "  |  IVA documentado " + dec(t.iva()) + "  |  Total " + dec(t.comIva()));

                pagina.titulo("Discriminação do IVA");
                for (var t : totais.discriminacao()) {
                    var i = t.parcela();
                    pagina.linha(t.moeda() + "  |  " + Objects.toString(i.regiao(), "") + "  " + i.regime()
                            + "  |  Taxa " + dec(i.taxa()) + "  |  Base " + dec(i.base()) + "  |  IVA " + dec(i.imposto()));
                }

                pagina.titulo("Faturas");
                for (var item : dados.itens()) {
                    var f = item.fatura();
                    pagina.linha(f.data() + "  |  " + f.tipo() + " " + f.numero() + "  |  "
                            + Objects.toString(f.fornecedor(), f.nif()) + " (" + f.nif() + ")");
                    pagina.linha("     " + f.moeda() + "  |  " + Objects.toString(f.categoria(), "Sem categoria")
                            + "  |  Sem IVA " + dec(f.semIva()) + "  |  IVA " + dec(f.iva()) + "  |  Total " + dec(f.comIva()));
                }
            }
            pdf.save(saida);
        }
    }

    private static String dec(java.math.BigDecimal valor) {
        return valor == null ? "-" : CamposContabilisticos.decimal(valor);
    }

    private PDFont fonte(PDDocument pdf) throws IOException {
        for (Path caminho : new Path[]{
                Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                Path.of("/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf")}) {
            if (Files.isRegularFile(caminho)) return PDType0Font.load(pdf, caminho.toFile());
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    private static final class Pagina implements AutoCloseable {
        private static final float MARGEM = 46;
        private static final float LARGURA = PDRectangle.A4.getWidth() - 2 * MARGEM;
        private final PDDocument pdf;
        private final PDFont fonte;
        private final String empresa;
        private PDPageContentStream stream;
        private float y;
        private int numero;

        Pagina(PDDocument pdf, PDFont fonte, String empresa) throws IOException {
            this.pdf = pdf;
            this.fonte = fonte;
            this.empresa = empresa;
            novaPagina();
        }

        void titulo(String texto) throws IOException {
            if (y < 90) novaPagina();
            y -= 10;
            linha(texto, 13, true);
            y -= 4;
        }

        void linha(String texto) throws IOException { linha(texto, 9.5f, false); }

        private void linha(String texto, float tamanho, boolean destaque) throws IOException {
            String limpo = suportado(texto);
            StringBuilder linha = new StringBuilder();
            float largura = 0;
            for (String palavra : limpo.split(" ", -1)) {
                float medida = fonte.getStringWidth(palavra + " ") * tamanho / 1000;
                if (largura + medida > LARGURA && !linha.isEmpty()) {
                    escrever(linha.toString(), tamanho, destaque);
                    linha.setLength(0);
                    largura = 0;
                }
                // Um identificador longo é partido sem omitir caracteres.
                if (medida > LARGURA) {
                    for (int codigo : palavra.codePoints().toArray()) {
                        String caracter = Character.toString(codigo);
                        float passo = fonte.getStringWidth(caracter) * tamanho / 1000;
                        if (largura + passo > LARGURA) {
                            escrever(linha.toString(), tamanho, destaque);
                            linha.setLength(0);
                            largura = 0;
                        }
                        linha.append(caracter);
                        largura += passo;
                    }
                    linha.append(' ');
                    largura += fonte.getStringWidth(" ") * tamanho / 1000;
                } else {
                    linha.append(palavra).append(' ');
                    largura += medida;
                }
            }
            if (!linha.isEmpty()) escrever(linha.toString(), tamanho, destaque);
        }

        private String suportado(String texto) throws IOException {
            StringBuilder resultado = new StringBuilder();
            for (int codigo : texto.codePoints().toArray()) {
                String letra = Character.isISOControl(codigo) ? " " : Character.toString(codigo);
                try {
                    fonte.getStringWidth(letra);
                    resultado.append(letra);
                } catch (IllegalArgumentException erro) {
                    resultado.append('?');
                }
            }
            return resultado.toString();
        }

        private void escrever(String texto, float tamanho, boolean destaque) throws IOException {
            if (y < MARGEM) novaPagina();
            textoEm(texto, MARGEM, y, tamanho, destaque);
            y -= tamanho + 4;
        }

        private void textoEm(String texto, float x, float vertical, float tamanho, boolean destaque) throws IOException {
            stream.setNonStrokingColor(destaque ? new java.awt.Color(15, 75, 86) : new java.awt.Color(30, 39, 48));
            stream.beginText();
            stream.setFont(fonte, tamanho);
            stream.newLineAtOffset(x, vertical);
            stream.showText(texto);
            stream.endText();
        }

        private void novaPagina() throws IOException {
            if (stream != null) stream.close();
            PDPage p = new PDPage(PDRectangle.A4);
            pdf.addPage(p);
            stream = new PDPageContentStream(pdf, p);
            y = PDRectangle.A4.getHeight() - MARGEM;
            textoEm("PROACT   /   GESTÃO DE FATURAS", MARGEM, y, 10, true);
            textoEm("Página " + (++numero), MARGEM, 26, 8, false);
            y -= 24;
            if (numero > 1) {
                String texto = suportado(empresa);
                if (texto.length() > 65) texto = texto.substring(0, 65);
                textoEm(texto, MARGEM, y, 9, true);
                y -= 20;
            }
        }

        @Override public void close() throws IOException { if (stream != null) stream.close(); }
    }
}
