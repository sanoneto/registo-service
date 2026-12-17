package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.config.FaturaLimites;
import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal.Fonte;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.multi.qrcode.QRCodeMultiReader;
import jakarta.annotation.PreDestroy;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.ScratchFile;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.Rectangle;
import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class DocumentosFiscais {
    public static final String PDF = "application/pdf";
    private static final int TEXTO_MAX = 48_000;
    private static final List<String> CAMPOS_OCR = List.of("nifEmitente", "numero", "dataEmissao", "total", "iva");
    private final FaturaLimites limites;
    private final DadosFiscais fiscal;
    private final TesseractLocal ocr;
    private final ExecutorService executor;

    public record Ficheiro(byte[] original, String tipo, int paginas, String sha256) {}
    public enum ModoExtracao { AUTOMATICA, QR, OCR }
    private record Pagina(Ficheiro ficheiro, int numero) {}
    private record LeituraQr(Fonte fonte, boolean descodificado) {}

    public DocumentosFiscais(FaturaLimites limites, DadosFiscais fiscal, TesseractLocal ocr) {
        this.limites = limites;
        this.fiscal = fiscal;
        this.ocr = ocr;
        // O Future pode terminar antes de o trabalhador voltar a aceitar a etapa seguinte.
        this.executor = new ThreadPoolExecutor(limites.concorrenciaDocumentos(), limites.concorrenciaDocumentos(),
                0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1), Thread.ofPlatform().daemon().name("faturas-doc-", 0).factory());
    }

    @PreDestroy
    void terminar() { executor.shutdownNow(); }

    public List<byte[]> lerUploads(List<MultipartFile> uploads, boolean exigido) {
        if (uploads == null || uploads.isEmpty()) {
            if (exigido) throw FaturaPedidoException.invalido("Selecione pelo menos um ficheiro.");
            return List.of();
        }
        if (uploads.size() > limites.ficheiros()) throw FaturaPedidoException.invalido("Demasiados ficheiros.");
        List<byte[]> originais = new ArrayList<>();
        long total = 0;
        for (var ficheiro : uploads) {
            total += ficheiro.getSize();
            if (ficheiro.isEmpty() || ficheiro.getSize() > limites.bytesFicheiro() || total > limites.bytesImportacao()) {
                throw new FaturaPedidoException(HttpStatus.PAYLOAD_TOO_LARGE, "LIMITE_FICHEIROS",
                        "Tamanho máximo da importação excedido ou ficheiro vazio.");
            }
            try (var stream = ficheiro.getInputStream()) {
                byte[] original = stream.readNBytes((int) ficheiro.getSize() + 1);
                if (original.length != ficheiro.getSize()) throw FaturaPedidoException.invalido("Tamanho do original incoerente.");
                originais.add(original);
            } catch (IOException erro) {
                throw FaturaPedidoException.invalido("Não foi possível ler o ficheiro enviado.");
            }
        }
        return originais;
    }

    public List<Ficheiro> inspecionar(List<byte[]> originais) {
        return limitado(() -> {
            List<Ficheiro> ficheiros = new ArrayList<>();
            Set<String> hashes = new HashSet<>();
            int paginas = 0;
            for (byte[] bytes : originais) {
                String tipo = identificar(bytes);
                int quantidade;
                if (PDF.equals(tipo)) {
                    try (PDDocument pdf = abrirPdf(bytes)) { quantidade = pdf.getNumberOfPages(); }
                } else {
                    imagem(bytes);
                    quantidade = 1;
                }
                paginas += quantidade;
                if (paginas > limites.paginas()) throw FaturaPedidoException.invalido("Número máximo de páginas excedido.");
                String hash = sha256(bytes);
                if (!hashes.add(hash)) throw FaturaPedidoException.invalido("Há páginas ou ficheiros repetidos na importação.");
                ficheiros.add(new Ficheiro(bytes, tipo, quantidade, hash));
            }
            return List.copyOf(ficheiros);
        });
    }

    public ExtracaoFiscal extrair(ExtracaoFiscal inicial, List<Ficheiro> ficheiros) {
        return extrair(inicial, ficheiros, ModoExtracao.AUTOMATICA);
    }

    public ExtracaoFiscal extrair(ExtracaoFiscal inicial, List<Ficheiro> ficheiros, ModoExtracao modo) {
        var parcial = new AtomicReference<>(inicial);
        try {
            return limitado(() -> extrairDentroDosLimites(inicial, ficheiros, modo, parcial));
        } catch (FaturaPedidoException erro) {
            var obtido = parcial.get();
            var avisos = new ArrayList<>(obtido.avisos());
            avisos.add(erro.getMessage() + " Pode tentar novamente ou preencher manualmente.");
            return new ExtracaoFiscal(obtido.fontes(), avisos);
        }
    }

    private ExtracaoFiscal extrairDentroDosLimites(ExtracaoFiscal inicial, List<Ficheiro> ficheiros, ModoExtracao modo,
                                                   AtomicReference<ExtracaoFiscal> parcial) throws IOException {
        var fontes = new ArrayList<>(inicial.fontes());
        var avisos = new ArrayList<>(inicial.avisos());
        var paginas = ficheiros.stream().flatMap(f -> java.util.stream.IntStream.range(0, f.paginas())
                .mapToObj(numero -> new Pagina(f, numero))).toList();

        if (modo != ModoExtracao.OCR) {
            boolean descodificado = false;
            boolean confirmadoNoOriginal = false;
            for (Pagina pagina : paginas) {
                verificarInterrupcao();
                var leitura = lerQr(pagina, modo == ModoExtracao.QR);
                descodificado |= leitura.descodificado();
                if (leitura.fonte() != null) {
                    confirmadoNoOriginal = true;
                    adicionar(fontes, leitura.fonte());
                    parcial.set(snapshot(fontes, avisos));
                }
            }
            if (!confirmadoNoOriginal && fontes.stream().noneMatch(f -> "QR".equals(f.origem()))) {
                avisos.add(descodificado
                        ? "O QR foi lido, mas os dados não correspondem a uma fatura fiscal suportada."
                        : "Não foi possível descodificar um QR fiscal nas páginas. Se o código estiver visível, tente novamente ou fotografe com melhor luz e focagem.");
            }
        }

        var pdfComTexto = new HashSet<Ficheiro>();
        for (Ficheiro ficheiro : ficheiros) {
            if (modo == ModoExtracao.QR || !PDF.equals(ficheiro.tipo())) continue;
            verificarInterrupcao();
            try (PDDocument pdf = abrirPdf(ficheiro.original())) {
                StringWriter texto = new StringWriter();
                Writer limitado = limitarTexto(texto);
                try {
                    var extrator = new PDFTextStripper();
                    extrator.setSortByPosition(true);
                    extrator.writeText(pdf, limitado);
                } catch (EOFException maximo) {
                    avisos.add("O texto incorporado foi limitado ao tamanho configurado.");
                }
                String textoPdf = texto.toString();
                if (!textoPdf.isBlank()) pdfComTexto.add(ficheiro);
                adicionar(fontes, fiscal.texto("PDF", textoPdf));
            }
        }

        boolean faltamDados = faltamCampos(fontes);
        boolean faltaFornecedor = fontes.stream().noneMatch(f -> f.campos().containsKey("nomeEmitente"));
        var paginasParaOcr = paginas.stream()
                .filter(pagina -> modo == ModoExtracao.OCR || (modo == ModoExtracao.AUTOMATICA
                        && (faltamDados || (faltaFornecedor && !pdfComTexto.contains(pagina.ficheiro())))))
                .limit(modo == ModoExtracao.OCR || faltamDados ? limites.paginasOcr() : 1)
                .toList();
        parcial.set(snapshot(fontes, avisos));
        if (!paginasParaOcr.isEmpty()) {
            boolean leuTexto = false;
            var novasFontes = new ArrayList<Fonte>();
            for (Pagina pagina : paginasParaOcr) {
                verificarInterrupcao();
                var imagem = ImagemFiscal.melhorar(renderizar(pagina));
                var texto = modo == ModoExtracao.OCR
                        ? ocr.lerTextoDisperso(imagem) : ocr.ler(imagem);
                var fonte = fiscal.texto("OCR", texto.orElse(""));
                leuTexto |= texto.filter(t -> !t.isBlank()).isPresent();
                boolean semCamposEssenciais = fonte.campos().keySet().stream().noneMatch(CAMPOS_OCR::contains);
                if (modo == ModoExtracao.AUTOMATICA && pagina.equals(paginasParaOcr.getFirst())
                        && faltamDados && semCamposEssenciais && !PDF.equals(pagina.ficheiro().tipo())) {
                    verificarInterrupcao();
                    var alternativa = ocr.lerTextoDisperso(imagem);
                    leuTexto |= alternativa.filter(t -> !t.isBlank()).isPresent();
                    adicionar(novasFontes, fiscal.texto("OCR", alternativa.orElse("")));
                }
                adicionar(novasFontes, fonte);
                if (modo == ModoExtracao.AUTOMATICA) {
                    novasFontes.forEach(sugestao -> adicionar(fontes, sugestao));
                    parcial.set(snapshot(fontes, avisos));
                    if (!faltamCampos(fontes)) break;
                }
            }
            if (modo == ModoExtracao.OCR && !novasFontes.isEmpty()) {
                int primeiraOcr = 0;
                while (primeiraOcr < fontes.size() && !"OCR".equals(fontes.get(primeiraOcr).origem())) primeiraOcr++;
                fontes.addAll(primeiraOcr, novasFontes);
            }
            if (novasFontes.isEmpty()) {
                avisos.add(leuTexto
                        ? "O OCR leu texto, mas não identificou campos fiscais utilizáveis."
                        : "O OCR não conseguiu ler texto ou atingiu o limite de processamento. Pode repetir ou preencher manualmente.");
            }
        }
        if (faltamCampos(fontes)) avisos.add("Faltam campos fiscais. Reveja os dados antes de confirmar.");
        if (fontes.stream().filter(f -> "QR".equals(f.origem())).map(f -> f.campos().get("numero")).distinct().count() > 1) {
            avisos.add("Há códigos QR de documentos diferentes. Confirme se as páginas pertencem à mesma fatura.");
        }
        return snapshot(fontes, avisos);
    }

    private static ExtracaoFiscal snapshot(List<Fonte> fontes, List<String> avisos) {
        return new ExtracaoFiscal(List.copyOf(new LinkedHashSet<>(fontes)), List.copyOf(new LinkedHashSet<>(avisos)));
    }

    public byte[] previsualizar(Ficheiro ficheiro, int pagina) {
        if (pagina < 0 || pagina >= ficheiro.paginas()) throw FaturaPedidoException.invalido("Página inválida.");
        return limitado(() -> {
            var saida = new ByteArrayOutputStream();
            ImageIO.write(renderizar(new Pagina(ficheiro, pagina)), "png", saida);
            return saida.toByteArray();
        });
    }

    private LeituraQr lerQr(Pagina pagina, boolean reforcar) throws IOException {
        BufferedImage imagem = renderizar(pagina);
        LeituraQr leitura = descodificarQr(imagem, false);
        if (leitura.fonte() != null) return leitura;
        var reducao = descodificarQr(ImagemFiscal.reduzir(imagem, 1200), false);
        if (reducao.fonte() != null) return reducao;
        boolean descodificado = leitura.descodificado() || reducao.descodificado();
        var melhorada = ImagemFiscal.melhorar(imagem);
        leitura = descodificarQr(melhorada, true);
        if (leitura.fonte() != null) return leitura;
        descodificado |= leitura.descodificado();
        if (reforcar) {
            leitura = descodificarQr(ImagemFiscal.orientar(melhorada, 6), true);
            if (leitura.fonte() != null) return leitura;
            descodificado |= leitura.descodificado();
        }
        if (!PDF.equals(pagina.ficheiro().tipo())) {
            for (int i = 0; i < 5; i++) {
                verificarInterrupcao();
                // Janelas sobrepostas à resolução original ajudam quando o código ocupa pouco espaço na página.
                var recorte = imagem(pagina.ficheiro().original(), i);
                leitura = descodificarQr(recorte, false);
                if (leitura.fonte() != null) return leitura;
                descodificado |= leitura.descodificado();
                if (reforcar) {
                    leitura = descodificarQr(ImagemFiscal.melhorar(recorte), true);
                    if (leitura.fonte() != null) return leitura;
                    descodificado |= leitura.descodificado();
                }
            }
        }
        return new LeituraQr(null, descodificado);
    }

    private LeituraQr descodificarQr(BufferedImage imagem, boolean inverter) {
        int w = imagem.getWidth();
        int h = imagem.getHeight();
        var pixels = new RGBLuminanceSource(w, h, imagem.getRGB(0, 0, w, h, null, 0, w));
        var leitura = descodificarQr(pixels);
        return inverter && !leitura.descodificado() ? descodificarQr(pixels.invert()) : leitura;
    }

    private LeituraQr descodificarQr(com.google.zxing.LuminanceSource pixels) {
        var bitmap = new BinaryBitmap(new HybridBinarizer(pixels));
        var opcoes = Map.of(DecodeHintType.TRY_HARDER, true);
        try {
            var fonte = fiscal.qr(new QRCodeReader().decode(bitmap, opcoes).getText());
            if (fonte == null) {
                try {
                    var fiscais = Arrays.stream(new QRCodeMultiReader().decodeMultiple(bitmap, opcoes))
                            .map(resultado -> fiscal.qr(resultado.getText())).filter(Objects::nonNull).distinct().limit(2).toList();
                    if (fiscais.size() == 1) fonte = fiscais.getFirst();
                } catch (com.google.zxing.NotFoundException ignorado) {
                    // A leitura do primeiro QR continua válida para o diagnóstico.
                }
            }
            return new LeituraQr(fonte, true);
        } catch (ReaderException ignorado) {
            return new LeituraQr(null, false);
        }
    }

    private BufferedImage renderizar(Pagina pagina) throws IOException {
        if (!PDF.equals(pagina.ficheiro().tipo())) return imagem(pagina.ficheiro().original());
        try (PDDocument pdf = abrirPdf(pagina.ficheiro().original())) {
            var caixa = pdf.getPage(pagina.numero()).getCropBox();
            float escala = Math.min(3, limites.ladoProcessado() / Math.max(caixa.getWidth(), caixa.getHeight()));
            PDFRenderer renderer = new PDFRenderer(pdf);
            renderer.setSubsamplingAllowed(true);
            return renderer.renderImage(pagina.numero(), escala, ImageType.RGB);
        }
    }

    private PDDocument abrirPdf(byte[] bytes) throws IOException {
        PDDocument pdf = Loader.loadPDF(new RandomAccessReadBuffer(bytes), () -> new ScratchFile(MemoryUsageSetting.setupMixed(8L << 20, 64L << 20)));
        boolean manter = false;
        try {
            var catalogo = pdf.getDocumentCatalog();
            var nomes = catalogo.getNames();
            if (pdf.isEncrypted() || pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > limites.paginas()
                    || catalogo.getOpenAction() instanceof org.apache.pdfbox.pdmodel.interactive.action.PDAction
                    || (nomes != null && (nomes.getJavaScript() != null || nomes.getEmbeddedFiles() != null))
                    || (catalogo.getAcroForm() != null && catalogo.getAcroForm().hasXFA())) {
                throw FaturaPedidoException.invalido("PDF cifrado, ativo ou fora dos limites permitidos.");
            }
            verificarEstruturaPdf(catalogo.getCOSObject());
            for (var pagina : pdf.getPages()) {
                var caixa = pagina.getCropBox();
                float w = caixa.getWidth();
                float h = caixa.getHeight();
                if (!Float.isFinite(w) || !Float.isFinite(h) || w < 1 || h < 1 || w > 20_000 || h > 20_000) {
                    throw FaturaPedidoException.invalido("Dimensões de página inválidas.");
                }
                for (var anotacao : pagina.getAnnotations()) {
                    if (Set.of("FileAttachment", "RichMedia", "Movie", "Screen", "Sound", "3D").contains(anotacao.getSubtype())
                            || anotacao.getCOSObject().containsKey(org.apache.pdfbox.cos.COSName.AA)) {
                        throw FaturaPedidoException.invalido("O PDF contém anexos ou conteúdo ativo.");
                    }
                }
            }
            manter = true;
            return pdf;
        } finally {
            if (!manter) pdf.close();
        }
    }

    private void verificarEstruturaPdf(COSDictionary raiz) throws IOException {
        var vistos = Collections.newSetFromMap(new IdentityHashMap<COSBase, Boolean>());
        var fila = new ArrayDeque<COSBase>();
        fila.push(raiz);
        while (!fila.isEmpty()) {
            verificarInterrupcao();
            COSBase objeto = fila.pop();
            if (!vistos.add(objeto)) continue;
            if (vistos.size() > 40_000 || fila.size() > 40_000) {
                throw FaturaPedidoException.invalido("Estrutura de PDF demasiado complexa.");
            }
            if (objeto instanceof COSDictionary dicionario) {
                String acao = dicionario.getNameAsString(COSName.S, "");
                if (Set.of("JavaScript", "Launch", "SubmitForm", "ImportData", "Rendition", "RichMediaExecute").contains(acao)
                        || dicionario.containsKey(COSName.AA)
                        || "EmbeddedFile".equals(dicionario.getNameAsString(COSName.TYPE))) {
                    throw FaturaPedidoException.invalido("O PDF contém anexos ou conteúdo ativo.");
                }
                if ("Image".equals(dicionario.getNameAsString(COSName.SUBTYPE))) {
                    int largura = dicionario.getInt(COSName.WIDTH);
                    int altura = dicionario.getInt(COSName.HEIGHT);
                    if (largura < 1 || altura < 1 || (long) largura * altura > limites.pixelsEntrada()) {
                        throw FaturaPedidoException.invalido("Uma imagem incorporada excede a resolução permitida.");
                    }
                }
                dicionario.getValues().stream().filter(Objects::nonNull).forEach(fila::push);
            } else if (objeto instanceof COSArray array) {
                for (COSBase item : array) if (item != null) fila.push(item);
            } else if (objeto instanceof COSObject indireto && indireto.getObject() != null) {
                fila.push(indireto.getObject());
            }
        }
    }

    private BufferedImage imagem(byte[] bytes) throws IOException {
        return imagem(bytes, -1);
    }

    private BufferedImage imagem(byte[] bytes, int quadrante) throws IOException {
        try (var entrada = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var leitores = ImageIO.getImageReaders(entrada);
            if (!leitores.hasNext()) throw FaturaPedidoException.invalido("Imagem inválida.");
            var leitor = leitores.next();
            try {
                leitor.setInput(entrada, true, true);
                int w = leitor.getWidth(0);
                int h = leitor.getHeight(0);
                if (w < 1 || h < 1 || (long) w * h > limites.pixelsEntrada()) {
                    throw FaturaPedidoException.invalido("A resolução da imagem excede o limite.");
                }
                ImageReadParam leitura = leitor.getDefaultReadParam();
                if (quadrante >= 0) {
                    int largura = Math.min(limites.ladoProcessado(), Math.max(1, w * 3 / 5));
                    int altura = Math.min(limites.ladoProcessado(), Math.max(1, h * 3 / 5));
                    int x = quadrante == 4 ? (w - largura) / 2 : quadrante % 2 == 0 ? 0 : w - largura;
                    int y = quadrante == 4 ? (h - altura) / 2 : quadrante < 2 ? 0 : h - altura;
                    leitura.setSourceRegion(new Rectangle(x, y, largura, altura));
                    w = largura;
                    h = altura;
                }
                int passo = Math.ceilDiv(Math.max(w, h), limites.ladoProcessado());
                leitura.setSourceSubsampling(passo, passo, 0, 0);
                return ImagemFiscal.orientar(leitor.read(0, leitura), ImagemFiscal.orientacaoExif(bytes));
            } finally {
                leitor.dispose();
            }
        }
    }

    private <T> T limitado(Callable<T> tarefa) {
        Future<T> futuro;
        try {
            futuro = executor.submit(tarefa);
        } catch (RejectedExecutionException erro) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "PROCESSAMENTO_OCUPADO", "Processamento ocupado. Tente novamente.");
        }
        try {
            return futuro.get(limites.segundosProcessamento(), TimeUnit.SECONDS);
        } catch (InterruptedException erro) {
            futuro.cancel(true);
            Thread.currentThread().interrupt();
            throw limiteProcessamento();
        } catch (TimeoutException erro) {
            futuro.cancel(true);
            throw limiteProcessamento();
        } catch (ExecutionException erro) {
            if (erro.getCause() instanceof FaturaPedidoException problema) throw problema;
            if (erro.getCause() instanceof Error fatal) throw fatal;
            throw FaturaPedidoException.invalido("O documento não pôde ser lido com segurança.");
        }
    }

    private static FaturaPedidoException limiteProcessamento() {
        return new FaturaPedidoException(HttpStatus.UNPROCESSABLE_ENTITY, "LIMITE_PROCESSAMENTO", "Tempo de processamento excedido.");
    }

    private static void verificarInterrupcao() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static Writer limitarTexto(StringWriter delegado) {
        return new Writer() {
            @Override
            public void write(char[] chars, int inicio, int tamanho) throws IOException {
                int restante = TEXTO_MAX - delegado.getBuffer().length();
                delegado.write(chars, inicio, Math.min(tamanho, restante));
                if (tamanho > restante) throw new EOFException();
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
    }

    private static void adicionar(List<Fonte> fontes, Fonte fonte) {
        if (!fonte.campos().isEmpty() && !fontes.contains(fonte)) fontes.add(fonte);
    }

    private static boolean faltamCampos(List<Fonte> fontes) {
        return CAMPOS_OCR.stream().anyMatch(campo -> fontes.stream().noneMatch(f -> f.campos().containsKey(campo)));
    }

    private static String identificar(byte[] bytes) {
        if (comeca(bytes, 0x25, 0x50, 0x44, 0x46, 0x2d)) return PDF;
        if (comeca(bytes, 0xff, 0xd8, 0xff)) return "image/jpeg";
        if (comeca(bytes, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) return "image/png";
        throw FaturaPedidoException.invalido("Só são aceites ficheiros PDF, JPG e PNG válidos.");
    }

    private static boolean comeca(byte[] bytes, int... assinatura) {
        if (bytes.length < assinatura.length) return false;
        for (int i = 0; i < assinatura.length; i++) if ((bytes[i] & 0xff) != assinatura[i]) return false;
        return true;
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException("SHA-256 indisponível.", erro);
        }
    }
}
