package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.config.FaturaLimites;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Component
public class TesseractLocal {
    private static final int MAX_TEXTO = 32_768;
    private static final Path PRLIMIT = Path.of("/usr/bin/prlimit");
    private final FaturaLimites limites;
    private final Semaphore vagas;

    public TesseractLocal(FaturaLimites limites) {
        this.limites = limites;
        this.vagas = new Semaphore(limites.concorrenciaOcr());
    }

    public Optional<String> ler(BufferedImage imagem) {
        return ler(imagem, "6");
    }

    public Optional<String> lerTextoDisperso(BufferedImage imagem) {
        return ler(imagem, "12");
    }

    private Optional<String> ler(BufferedImage imagem, String segmentacao) {
        if (!vagas.tryAcquire()) return Optional.empty();
        Path ficheiro = null;
        Path saida = null;
        Process processo = null;
        try {
            ficheiro = Files.createTempFile("proact-ocr-", ".png");
            saida = Files.createTempFile("proact-ocr-", ".txt");
            ImageIO.write(imagem, "png", ficheiro.toFile());
            List<String> comando = new ArrayList<>();
            if (Files.isExecutable(PRLIMIT)) {
                comando.addAll(List.of(PRLIMIT.toString(), "--as=" + limites.memoriaOcrMiB() * 1_048_576L,
                        "--cpu=" + limites.segundosOcrPagina(), "--fsize=" + MAX_TEXTO, "--"));
            }
            comando.addAll(List.of(limites.executavelOcr(), ficheiro.toString(), "stdout", "-l", limites.idiomaOcr(), "--psm", segmentacao));
            var builder = new ProcessBuilder(comando).redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(saida.toFile());
            builder.environment().put("OMP_THREAD_LIMIT", "1");
            processo = builder.start();
            if (!processo.waitFor(limites.segundosOcrPagina(), TimeUnit.SECONDS) || processo.exitValue() != 0) {
                return Optional.empty();
            }
            try (var stream = Files.newInputStream(saida)) {
                byte[] texto = stream.readNBytes(MAX_TEXTO + 1);
                return texto.length > MAX_TEXTO ? Optional.empty()
                        : Optional.of(new String(texto, StandardCharsets.UTF_8));
            }
        } catch (IOException erro) {
            return Optional.empty();
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            if (processo != null && processo.isAlive()) processo.destroyForcibly();
            apagar(ficheiro);
            apagar(saida);
            vagas.release();
        }
    }

    private static void apagar(Path caminho) {
        if (caminho == null) return;
        try {
            Files.deleteIfExists(caminho);
        } catch (IOException erro) {
            caminho.toFile().deleteOnExit();
        }
    }
}
