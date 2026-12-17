package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Component
@RequiredArgsConstructor
public class GeradorRelatorios {
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("uuuu/MM");
    private final DocumentStorageService arquivo;
    private final ObjectMapper json;
    private final RelatorioCsv csv = new RelatorioCsv();
    private final RelatorioXlsx xlsx = new RelatorioXlsx();
    private final RelatorioPdf pdf = new RelatorioPdf();

    public static class LimiteAtingido extends IOException {}
    public static class OriginalInvalido extends IOException {}

    public void gerar(FormatoExportacao formato, LoteContabilistico dados, OutputStream destino,
                      long maxBytes, Instant limite) throws IOException {
        var saida = limitado(destino, maxBytes, limite);
        switch (formato) {
            case CSV -> csv.escrever(dados, saida);
            case XLSX -> xlsx.escrever(dados, saida);
            case PDF -> pdf.escrever(dados, saida);
            case ZIP -> zip(dados, saida, limite);
        }
        saida.flush();
    }

    private record Manifesto(UUID lote, Instant geradoEm, List<Entrada> documentos) {}
    private record Entrada(UUID faturaId, UUID documentoId, String nome, int tamanho, String sha256, String tipo) {}

    private void zip(LoteContabilistico dados, OutputStream destino, Instant limite) throws IOException {
        var manifesto = new ArrayList<Entrada>();
        try (ZipOutputStream zip = new ZipOutputStream(semFechar(destino))) {
            zip.setLevel(Deflater.BEST_SPEED);
            relatorio(zip, "relatorios/faturas.xlsx", stream -> xlsx.escrever(dados, stream));
            relatorio(zip, "relatorios/faturas.csv", stream -> csv.escrever(dados, stream));
            relatorio(zip, "relatorios/faturas.pdf", stream -> pdf.escrever(dados, stream));

            byte[] buffer = new byte[64 * 1024];
            for (var item : dados.itens()) {
                for (var doc : item.originais()) {
                    verificarPrazo(limite);
                    String nome = "originais/" + MES.format(item.fatura().data()) + "/" + item.fatura().id()
                            + "/" + (doc.ordem() + 1) + "-" + doc.id() + extensao(doc.tipo());
                    zip.putNextEntry(new ZipEntry(nome));
                    copiarOriginal(doc, zip, buffer, limite);
                    zip.closeEntry();
                    manifesto.add(new Entrada(item.fatura().id(), doc.id(), nome, doc.tamanho(), doc.sha256(), doc.tipo()));
                }
            }
            relatorio(zip, "manifesto.json", stream -> json.writeValue(stream, new Manifesto(dados.id(), dados.geracao(), manifesto)));
        }
    }

    private void copiarOriginal(LoteContabilistico.Original doc, OutputStream saida, byte[] buffer, Instant limite) throws IOException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        int total = 0;
        try (var entrada = new DigestInputStream(arquivo.abrirOriginal(doc.chave(), doc.tamanho()), sha)) {
            while (total < doc.tamanho()) {
                verificarPrazo(limite);
                int lidos = entrada.read(buffer, 0, Math.min(buffer.length, doc.tamanho() - total));
                if (lidos < 0) throw new OriginalInvalido();
                saida.write(buffer, 0, lidos);
                total += lidos;
            }
            if (entrada.read() != -1) throw new OriginalInvalido();
        }
        if (!HexFormat.of().formatHex(sha.digest()).equals(doc.sha256())) throw new OriginalInvalido();
    }

    private static String extensao(String formato) throws OriginalInvalido {
        return switch (formato) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> throw new OriginalInvalido();
        };
    }

    @FunctionalInterface
    private interface Escrita { void em(OutputStream saida) throws IOException; }

    private static void relatorio(ZipOutputStream zip, String caminho, Escrita escrita) throws IOException {
        zip.putNextEntry(new ZipEntry(caminho));
        escrita.em(semFechar(zip));
        zip.closeEntry();
    }

    private static OutputStream semFechar(OutputStream destino) {
        return new FilterOutputStream(destino) {
            @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
            @Override public void close() throws IOException { flush(); }
        };
    }

    private static OutputStream limitado(OutputStream destino, long maxBytes, Instant limite) {
        return new FilterOutputStream(destino) {
            private long total;

            @Override public void write(int valor) throws IOException {
                contar(1);
                out.write(valor);
            }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                contar(len);
                out.write(b, off, len);
            }

            private void contar(int bytes) throws IOException {
                verificarPrazo(limite);
                if (bytes > maxBytes - total) throw new LimiteAtingido();
                total += bytes;
            }
        };
    }

    private static void verificarPrazo(Instant limite) throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted() || !Instant.now().isBefore(limite)) {
            throw new InterruptedIOException("Prazo do relatório excedido.");
        }
    }
}
