package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.config.FaturaLimites;
import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentosFiscaisTest {
    static final String QR = "A:123456789*B:999999990*C:PT*D:FT*E:N*F:20211008*G:FT TESTE/19*H:TESTE123-19"
            + "*I1:PT*I7:100.00*I8:23.00*J1:PT-AC*J3:100.00*J4:4.00*N:27.00*O:227.00*Q:TEST*R:9999";
    private final FaturaLimites limites = new FaturaLimites(1_000_000, 2_000_000, 4, 3,
            1_000_000, 1000, 2, 1, 1, 8, 2, 384, "nao-existe-proact-test", "por");
    private final DadosFiscais fiscal = new DadosFiscais();
    private final TesseractLocal ocr = mock(TesseractLocal.class);
    private final DocumentosFiscais docs = new DocumentosFiscais(limites, fiscal, ocr);

    @AfterEach void terminar() { docs.terminar(); }

    @Test
    void qrCompletoProcuraFornecedorNaImagemComUmaSoLeituraOcr() throws Exception {
        when(ocr.ler(any())).thenReturn(Optional.of("Papelaria Exemplo Lda\nNIF emitente: 123456789\nNIF cliente: 999999990"));
        var imagem = new BufferedImage(120, 120, BufferedImage.TYPE_INT_RGB);
        var dados = docs.extrair(new ExtracaoFiscal(List.of(fiscal.qr(QR)), List.of()),
                docs.inspecionar(List.of(png(imagem), png(new BufferedImage(121, 120, BufferedImage.TYPE_INT_RGB)))));
        assertEquals(List.of("QR", "OCR"), dados.fontes().stream().map(ExtracaoFiscal.Fonte::origem).toList());
        assertEquals("Papelaria Exemplo Lda", dados.fontes().getLast().campos().get("nomeEmitente"));
        assertFalse(fiscal.texto("OCR", "Papelaria Cliente Lda\nNIF cliente: 999999990")
                .campos().containsKey("nomeEmitente"));
        verify(ocr, times(1)).ler(any());
    }

    @Test
    void qrFiscalPortuguesDentroDePdfTemPrecedenciaSobreTextoEApresentaAmbos() throws Exception {
        byte[] pdf = pdf(2, true, true);
        var ficheiros = docs.inspecionar(List.of(pdf));
        assertEquals(2, ficheiros.getFirst().paginas());
        var dados = docs.extrair(vazio(), ficheiros);
        assertEquals(List.of("QR", "PDF"), dados.fontes().stream().map(ExtracaoFiscal.Fonte::origem).toList());
        assertEquals("227.00", dados.fontes().getFirst().campos().get("total"));
        assertEquals("230.00", dados.fontes().getLast().campos().get("total"));
        assertEquals(new BigDecimal("4.00"), dados.fontes().getFirst().parcelas().getLast().imposto());
        assertNull(dados.fontes().getFirst().parcelas().getLast().taxa());
        assertTrue(docs.previsualizar(ficheiros.getFirst(), 1).length > 100);
        verifyNoInteractions(ocr);
    }

    @Test
    void pdfDigitalizadoAcionaOcrEDisponibilizaCamposSemAlterarOriginal() throws Exception {
        byte[] pdf = pdf(2, false, false);
        when(ocr.ler(any())).thenReturn(Optional.of("NIF emitente: 123456789\nFT TESTE/19\n"
                + "Data: 08/10/2021\nTotal: 227,00\nTotal IVA: 27,00\nMoeda: EUR"));
        var ficheiros = docs.inspecionar(List.of(pdf));
        var dados = docs.extrair(vazio(), ficheiros);
        assertEquals("OCR", dados.fontes().getFirst().origem());
        assertEquals("227.00", dados.fontes().getFirst().campos().get("total"));
        assertEquals("2021-10-08", dados.fontes().getFirst().campos().get("dataEmissao"));
        assertArrayEquals(pdf, ficheiros.getFirst().original());
        verify(ocr, times(1)).ler(any());
    }

    @Test
    void aceitaRevisaoManualQuandoExecutavelOcrNaoExiste() throws Exception {
        var indisponivel = new TesseractLocal(limites);
        assertTrue(indisponivel.ler(new BufferedImage(12, 12, BufferedImage.TYPE_INT_RGB)).isEmpty());
        when(ocr.ler(any())).thenReturn(Optional.empty());
        var dados = docs.extrair(vazio(), docs.inspecionar(List.of(pdf(1, false, false))));
        assertTrue(dados.fontes().isEmpty());
        assertTrue(dados.avisos().stream().anyMatch(a -> a.contains("manualmente")));
    }

    @Test
    void limitaOcrMesmoQuandoAsPaginasNaoPreenchemCampos() throws Exception {
        when(ocr.ler(any())).thenReturn(Optional.of("texto sem dados fiscais"));
        var dados = docs.extrair(vazio(), docs.inspecionar(List.of(pdf(3, false, false))));
        assertTrue(dados.fontes().isEmpty());
        verify(ocr, times(2)).ler(any());
    }

    @Test
    void rejeitaFormatosDisfarcadosExcessoDePaginasResolucaoERepeticao() throws Exception {
        assertThrows(FaturaPedidoException.class, () -> docs.inspecionar(List.of("<svg/>".getBytes())));
        byte[] grande = pdf(4, false, false);
        assertThrows(FaturaPedidoException.class, () -> docs.inspecionar(List.of(grande)));
        byte[] imagem = png(new BufferedImage(1100, 1000, BufferedImage.TYPE_INT_RGB));
        assertThrows(FaturaPedidoException.class, () -> docs.inspecionar(List.of(imagem)));
        byte[] pagina = pdf(1, false, false);
        assertThrows(FaturaPedidoException.class, () -> docs.inspecionar(List.of(pagina, pagina)));
    }

    @Test
    void rejeitaPdfQueTentaExecutarJavaScriptAoAbrir() throws Exception {
        byte[] ativo;
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.getDocumentCatalog().setOpenAction(new org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript("fixture"));
            pdf.save(bytes);
            ativo = bytes.toByteArray();
        }
        assertThrows(FaturaPedidoException.class, () -> docs.inspecionar(List.of(ativo)));
    }

    @Test
    void interrompeExtracaoOcupadaEDeixaDisponivelARevisao() throws Exception {
        var curto = new FaturaLimites(1_000_000, 2_000_000, 4, 3, 1_000_000, 800,
                2, 1, 1, 1, 2, 384, "nao-existe-proact-test", "por");
        var limitado = new DocumentosFiscais(curto, fiscal, ocr);
        var interrompido = new java.util.concurrent.CountDownLatch(1);
        when(ocr.ler(any())).thenAnswer(chamada -> {
            try {
                Thread.sleep(8000);
            } catch (InterruptedException cancelado) {
                interrompido.countDown();
                Thread.currentThread().interrupt();
            }
            return Optional.empty();
        });
        try {
            var ficheiros = docs.inspecionar(List.of(pdf(1, false, false)));
            var extracao = limitado.extrair(vazio(), ficheiros);
            assertTrue(extracao.avisos().stream().anyMatch(aviso -> aviso.contains("Tempo de processamento excedido")));
            assertTrue(interrompido.await(2, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            limitado.terminar();
        }
    }

    @Test
    void descodificaQrEmFotografiaRodadaComBaixaLuzEDesfocagemLigeira() throws Exception {
        var qr = qrImagem();
        var pagina = new BufferedImage(680, 760, BufferedImage.TYPE_INT_RGB);
        var desenho = pagina.createGraphics();
        desenho.setColor(new java.awt.Color(0x484848));
        desenho.fillRect(0, 0, pagina.getWidth(), pagina.getHeight());
        desenho.drawImage(qr, 425, 480, 210, 210, null);
        desenho.dispose();
        for (int y = 0; y < pagina.getHeight(); y++) for (int x = 0; x < pagina.getWidth(); x++) {
            int nivel = 36 + (pagina.getRGB(x, y) & 255) / 8;
            pagina.setRGB(x, y, (nivel << 16) | (nivel << 8) | nivel);
        }
        var desfocada = new java.awt.image.ConvolveOp(new java.awt.image.Kernel(3, 3,
                new float[]{0, .1f, 0, .15f, .5f, .15f, 0, .1f, 0}))
                .filter(pagina, null);
        byte[] foto = png(ImagemFiscal.orientar(desfocada, 8));
        byte[] copia = foto.clone();
        var ficheiros = docs.inspecionar(List.of(foto));
        var resultado = docs.extrair(vazio(), ficheiros, DocumentosFiscais.ModoExtracao.QR);
        assertEquals("227.00", resultado.fontes().getFirst().campos().get("total"));
        assertArrayEquals(copia, ficheiros.getFirst().original());
        verifyNoInteractions(ocr);
    }

    @Test
    void orientaJpegPeloExifApenasNaPrevisualizacao() throws Exception {
        var bruto = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(80, 120, BufferedImage.TYPE_INT_RGB), "jpeg", bruto);
        var exif = java.util.HexFormat.of().parseHex("ffe1002245786966000049492a0008000000010012010300010000000600000000000000");
        var comExif = new ByteArrayOutputStream();
        var jpeg = bruto.toByteArray();
        comExif.write(jpeg, 0, 2);
        comExif.write(exif);
        comExif.write(jpeg, 2, jpeg.length - 2);
        var original = comExif.toByteArray();
        var ficheiro = docs.inspecionar(List.of(original)).getFirst();
        try (var stream = new java.io.ByteArrayInputStream(docs.previsualizar(ficheiro, 0))) {
            var imagem = ImageIO.read(stream);
            assertEquals(120, imagem.getWidth());
            assertEquals(80, imagem.getHeight());
        }
        assertArrayEquals(original, ficheiro.original());
    }

    @Test
    void aceitaInspecoesConsecutivasComUmTrabalhador() throws Exception {
        var imagem = png(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB));
        for (int i = 0; i < 100; i++) {
            assertEquals(1, docs.inspecionar(List.of(imagem)).size());
        }
    }

    @Test
    void repeteOcrSemQrEDeixaValoresAmbiguosParaRevisao() throws Exception {
        var imagem = png(new BufferedImage(160, 240, BufferedImage.TYPE_INT_RGB));
        when(ocr.lerTextoDisperso(any())).thenReturn(Optional.of(
                "NIF emitente: 123456789\nFT T/12\nData: 08/10/2021\nTotal:\n229,00 EUR\nTotal IVA: 27,00\nTotal IVA: 28,00"));
        var dados = docs.extrair(vazio(), docs.inspecionar(List.of(imagem)), DocumentosFiscais.ModoExtracao.OCR);
        var campos = dados.fontes().getFirst().campos();
        assertEquals("229.00", campos.get("total"));
        assertFalse(campos.containsKey("iva"));
        assertFalse(fiscal.qr(QR.replace("*I8:23.00", "").replace("*J4:4.00", "").replace("*N:27.00", ""))
                .campos().containsKey("iva"));
        verify(ocr).lerTextoDisperso(any());
        verify(ocr, never()).ler(any());
    }

    @Test
    void normalizaNotaDeCreditoEmMoedaIsoEMantemPrecisao() {
        var dados = fiscal.normalizar(new FaturaFiscal("PT", "PT123456789", null, null, "nc", "NC S/49", null,
                LocalDate.of(2022, 1, 1), "usd", new BigDecimal("29.9876"), new BigDecimal("0.12"),
                List.of(new FaturaFiscal.ParcelaIva("PT", "NORMAL", new BigDecimal("23"), BigDecimal.ONE, new BigDecimal("0.12")))));
        assertEquals("USD", dados.moeda());
        assertEquals("123456789", dados.nifEmitente());
        assertEquals(new BigDecimal("-29.9876"), dados.total());
        assertEquals(new BigDecimal("-0.1200"), dados.parcelas().getFirst().imposto());
        assertEquals("S/49", DadosFiscais.numeroNormalizado(dados.tipo(), dados.numero()));
        assertNull(fiscal.qr(QR.replace("D:FT", "D:GT")));
        assertNull(fiscal.qr(QR.replace("F:20211008", "F:20210230")));
    }

    static ExtracaoFiscal vazio() { return new ExtracaoFiscal(List.of(), List.of()); }

    static byte[] pdf(int paginas, boolean texto, boolean qr) throws Exception {
        try (PDDocument pdf = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            for (int i = 0; i < paginas; i++) {
                PDPage pagina = new PDPage(PDRectangle.A5);
                pdf.addPage(pagina);
                if (i != 0 || (!texto && !qr)) continue;
                try (var conteudo = new PDPageContentStream(pdf, pagina)) {
                    if (qr) conteudo.drawImage(LosslessFactory.createFromImage(pdf, qrImagem()), 25, 30, 200, 200);
                    if (texto) {
                        conteudo.beginText();
                        conteudo.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                        conteudo.newLineAtOffset(25, 550);
                        for (String linha : List.of("FT TESTE/19", "NIF emitente: 123456789", "Data: 08/10/2021",
                                "Total: 230,00", "Total IVA: 27,00", "Moeda: EUR")) {
                            conteudo.showText(linha);
                            conteudo.newLineAtOffset(0, -16);
                        }
                        conteudo.endText();
                    }
                }
            }
            pdf.save(bytes);
            return bytes.toByteArray();
        }
    }

    static byte[] png(BufferedImage imagem) throws IOException {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(imagem, "png", buffer);
        return buffer.toByteArray();
    }

    private static BufferedImage qrImagem() throws Exception {
        var matriz = new QRCodeWriter().encode(QR, BarcodeFormat.QR_CODE, 450, 450);
        var imagem = new BufferedImage(450, 450, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 450; y++) for (int x = 0; x < 450; x++) {
            imagem.setRGB(x, y, matriz.get(x, y) ? 0x000000 : 0xffffff);
        }
        return imagem;
    }
}
