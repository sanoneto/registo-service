package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.*;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class GeradorRelatoriosTest {
    private static final UUID LOTE = new UUID(0, 100);
    private static final UUID ORIGINAL = new UUID(0, 200);
    private static final Instant GERACAO = Instant.parse("2026-03-01T10:00:00Z");
    private static final LocalDate DATA = LocalDate.of(2024, 2, 29);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    @TempDir Path temp;

    @Test
    void geraValidaEExportaExemplosDosQuatroFormatos() throws Exception {
        var originais = Map.of(1, pdfOriginal(1), 2, pdfOriginal(2), 3, pdfOriginal(3));
        var dados = exemplo(originais);
        var gerador = new GeradorRelatorios(arquivoPorChave(chave ->
                new ByteArrayInputStream(originais.get(Integer.parseInt(chave)))), json);
        Path pasta = System.getProperty("faturas.exemplos.dir") == null ? temp
                : Path.of(System.getProperty("faturas.exemplos.dir")).toAbsolutePath();
        Files.createDirectories(pasta);
        for (var formato : FormatoExportacao.values()) {
            Path ficheiro = pasta.resolve("proact-faturas-exemplo." + formato.extensao());
            try (var stream = Files.newOutputStream(ficheiro)) {
                gerador.gerar(formato, dados, stream, 20L << 20, Instant.now().plusSeconds(20));
            }
            assertTrue(Files.size(ficheiro) > 40);
        }

        try (var livro = new XSSFWorkbook(Files.newInputStream(pasta.resolve("proact-faturas-exemplo.xlsx")))) {
            assertEquals(5, livro.getNumberOfSheets());
            var folha = livro.getSheet("Faturas");
            assertEquals(CellType.NUMERIC, folha.getRow(1).getCell(1).getCellType());
            assertEquals(DATA, folha.getRow(1).getCell(1).getLocalDateTimeCellValue().toLocalDate());
            assertEquals(CellType.STRING, folha.getRow(1).getCell(2).getCellType());
            assertEquals("=2+2", folha.getRow(1).getCell(2).getStringCellValue());
            assertEquals(-12.30, folha.getRow(2).getCell(12).getNumericCellValue(), .001);
            assertEquals(110.70, livro.getSheet("Resumo").getRow(7).getCell(4).getNumericCellValue(), .001);
            assertEquals(90, livro.getSheet("IVA").getRow(1).getCell(4).getNumericCellValue(), .001);
        }

        String csv = Files.readString(pasta.resolve("proact-faturas-exemplo.csv"));
        assertTrue(csv.contains("\"'=2+2\""));
        assertTrue(csv.contains(";-10;-2,3;-12,3"));
        assertTrue(csv.contains("2024-02-29"));
        assertEquals(3, csv.lines().filter(l -> l.contains("DEMO/")).count());

        try (var pdf = Loader.loadPDF(pasta.resolve("proact-faturas-exemplo.pdf").toFile())) {
            String texto = new PDFTextStripper().getText(pdf);
            assertTrue(texto.contains("Empresa Sintética"));
            assertTrue(texto.contains("IVA documentado 20.7"));
            assertTrue(texto.contains("DEMO/2"));
            assertTrue(texto.contains("USD"));
        }

        var conteudo = new HashMap<String, byte[]>();
        try (var zip = new ZipInputStream(Files.newInputStream(pasta.resolve("proact-faturas-exemplo.zip")))) {
            for (var entrada = zip.getNextEntry(); entrada != null; entrada = zip.getNextEntry()) {
                assertNull(conteudo.put(entrada.getName(), zip.readAllBytes()));
                assertFalse(entrada.getName().contains(".."));
            }
        }
        assertEquals(7, conteudo.size());
        for (String nome : List.of("faturas.xlsx", "faturas.csv", "faturas.pdf")) {
            assertTrue(conteudo.containsKey("relatorios/" + nome));
        }
        var manifesto = json.readTree(conteudo.get("manifesto.json")).get("documentos");
        assertEquals(3, manifesto.size());
        for (int n = 1; n <= 3; n++) {
            var entrada = manifesto.get(n - 1);
            String nome = entrada.get("nome").asText();
            byte[] original = originais.get(n);
            assertTrue(nome.startsWith("originais/2024/02/"));
            assertEquals(new UUID(0, 200 + n).toString(), entrada.get("documentoId").asText());
            assertEquals(original.length, entrada.get("tamanho").asInt());
            assertEquals(sha(original), entrada.get("sha256").asText());
            assertArrayEquals(original, conteudo.get(nome));
        }
    }

    @Test
    void protegeCsvERecusaZipComOriginalAlteradoOuTamanhoExcedido() throws Exception {
        assertEquals("'  =test", RelatorioCsv.proteger("  =test"));
        assertEquals("'\t@valor", RelatorioCsv.proteger("\t@valor"));
        assertEquals("Conta regular", RelatorioCsv.proteger("Conta regular"));
        byte[] original = pdfOriginal(1);
        var dados = exemplo(Map.of(1, original, 2, original, 3, original));
        byte[] alterado = original.clone();
        alterado[0] = 0;
        var gerador = new GeradorRelatorios(arquivo(() -> new ByteArrayInputStream(alterado)), json);
        assertThrows(GeradorRelatorios.OriginalInvalido.class, () -> gerador.gerar(FormatoExportacao.ZIP, dados,
                OutputStream.nullOutputStream(), 10L << 20, Instant.now().plusSeconds(15)));
        assertThrows(GeradorRelatorios.LimiteAtingido.class, () -> gerador.gerar(FormatoExportacao.CSV, dados,
                OutputStream.nullOutputStream(), 16, Instant.now().plusSeconds(10)));
    }

    @Test
    void geraZipComOriginaisGrandesEmStreamingEMedeHeap() throws Exception {
        int bytes = 96 << 20;
        var digest = MessageDigest.getInstance("SHA-256");
        byte[] bloco = new byte[64 << 10];
        new Random(1733).nextBytes(bloco);
        for (int i = 0; i < bytes / bloco.length; i++) digest.update(bloco);
        String sha = HexFormat.of().formatHex(digest.digest());
        int quantidade = 2000;
        var itens = new ArrayList<LoteContabilistico.Item>(quantidade);
        for (int i = 0; i < quantidade; i++) {
            var docs = i == 0 ? List.of(new LoteContabilistico.Original(ORIGINAL, 0, "application/pdf", bytes, sha, "sintetico")) : List.<LoteContabilistico.Original>of();
            itens.add(new LoteContabilistico.Item(linha(i + 1, "EUR", "123", "23", "Fornecedor sintético"), List.of(), docs));
        }
        var dados = new LoteContabilistico(LOTE,"Empresa Sintética","500000000",DATA,DATA,GERACAO,OpcoesCsv.normalizar(null),itens);
        var monitor = java.lang.management.ManagementFactory.getMemoryMXBean();
        var sistema = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        long inicio = System.nanoTime();
        long cpu = sistema.getProcessCpuTime();
        long base = monitor.getHeapMemoryUsage().getUsed();
        AtomicLong pico = new AtomicLong(base);
        var gerador = new GeradorRelatorios(arquivo(() -> new InputStream() {
            int restante = bytes;
            @Override public int read() {
                if (restante <= 0) return -1;
                int posicao = (bytes - restante) % bloco.length;
                restante--;
                return bloco[posicao] & 0xFF;
            }
            @Override public int read(byte[] b, int off, int len) {
                if (restante <= 0) return -1;
                int posicao = (bytes - restante) % bloco.length;
                int n = Math.min(Math.min(len, restante), bloco.length - posicao);
                System.arraycopy(bloco, posicao, b, off, n);
                restante -= n;
                return n;
            }
        }), json);
        var bytesGerados = new AtomicLong();
        OutputStream medido = new OutputStream() {
            @Override public void write(int valor) { bytesGerados.incrementAndGet(); }
            @Override public void write(byte[] buffer, int off, int tamanho) { bytesGerados.addAndGet(tamanho); }
        };
        try (var amostrador = Executors.newSingleThreadScheduledExecutor()) {
            var tarefa = amostrador.scheduleAtFixedRate(() -> pico.accumulateAndGet(monitor.getHeapMemoryUsage().getUsed(), Math::max),
                    0, 20, TimeUnit.MILLISECONDS);
            try {
                gerador.gerar(FormatoExportacao.ZIP, dados, medido, 128L << 20, Instant.now().plusSeconds(60));
            } finally {
                tarefa.cancel(false);
            }
        }
        System.out.printf(Locale.ROOT, "MEDICAO_EXPORTACAO linhas=%d originalMiB=96 zipMiB=%.1f decorridoMs=%d cpuMs=%d heapInicialMiB=%.1f heapPicoMiB=%.1f%n",
                quantidade, bytesGerados.get() / 1048576d, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio),
                TimeUnit.NANOSECONDS.toMillis(sistema.getProcessCpuTime() - cpu), base / 1048576d, pico.get() / 1048576d);
        assertTrue(bytesGerados.get() > 90L * 1048576);
        assertTrue(pico.get() <= Runtime.getRuntime().maxMemory());
    }

    private static LoteContabilistico exemplo(Map<Integer, byte[]> originais) throws Exception {
        var a = new LoteContabilistico.Item(linha(1, "EUR", "123", "23", "=2+2"),
                List.of(iva("100", "23")), List.of(referencia(1, originais.get(1))));
        var b = new LoteContabilistico.Item(linha(2, "EUR", "-12.30", "-2.30", "Fornecedor Sintético"),
                List.of(iva("-10", "-2.30")), List.of(referencia(2, originais.get(2))));
        var c = new LoteContabilistico.Item(linha(3, "USD", "70", "0", "Fornecedor Exemplo"),
                List.of(), List.of(referencia(3, originais.get(3))));
        return new LoteContabilistico(LOTE, "Empresa Sintética", "500000000", DATA, DATA, GERACAO,
                OpcoesCsv.normalizar(new OpcoesCsv(OpcoesCsv.Separador.PONTO_VIRGULA, OpcoesCsv.Decimal.VIRGULA, true, false)), List.of(a, b, c));
    }

    private static Linha linha(int id, String moeda, String total, String iva, String fornecedor) {
        var bruto = new BigDecimal(total);
        var imposto = new BigDecimal(iva);
        return new Linha(new UUID(0,id), DATA, "PT", "123456789", fornecedor, "Serviços", imposto.signum() < 0 ? "NC" : "FT",
                "DEMO/" + id, "SINTETICO-" + id, moeda, bruto.subtract(imposto), imposto, bruto);
    }

    private static Iva iva(String base, String iva) {
        return new Iva("PT", "NORMAL", new BigDecimal("23"), new BigDecimal(base), new BigDecimal(iva));
    }

    private static LoteContabilistico.Original referencia(int n, byte[] original) throws Exception {
        return new LoteContabilistico.Original(new UUID(0, 200 + n), 0, "application/pdf",
                original.length, sha(original), Integer.toString(n));
    }

    private static byte[] pdfOriginal(int numero) throws IOException {
        try (var pdf = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            var pagina = new PDPage();
            pdf.addPage(pagina);
            try (var stream = new PDPageContentStream(pdf, pagina)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 16);
                stream.newLineAtOffset(45, 750);
                stream.showText("Original sintético de demonstração DEMO/" + numero);
                stream.endText();
            }
            pdf.save(bytes);
            return bytes.toByteArray();
        }
    }

    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static DocumentStorageService arquivo(java.util.function.Supplier<InputStream> input) {
        return arquivoPorChave(chave -> input.get());
    }

    private static DocumentStorageService arquivoPorChave(java.util.function.Function<String, InputStream> input) {
        return new DocumentStorageService() {
            public void guardar(String chave, String tipo, byte[] original) { fail("Não deve carregar documentos para a memória."); }
            public Optional<byte[]> ler(String chave, int maxBytes) { return fail("Deve usar streaming."); }
            public URI assinarDownload(String chave) { return fail("Não deve assinar no gerador."); }
            public InputStream abrirOriginal(String chave, int tamanhoEsperado) { return input.apply(chave); }
        };
    }
}
