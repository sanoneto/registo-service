package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

@Component
@Slf4j
@ConditionalOnProperty(prefix = "faturas.exportacoes", name = "enabled", havingValue = "true")
public class ProcessadorExportacoes implements AutoCloseable {
    private final ExportacoesService exportacoes;
    private final DocumentStorageService armazenamento;
    private final GeradorRelatorios gerador;
    private final LimitesExportacao limites;
    private final ExecutorService processos;
    private final Semaphore vagas;

    public ProcessadorExportacoes(ExportacoesService exportacoes, DocumentStorageService armazenamento,
                                  GeradorRelatorios gerador, LimitesExportacao limites) {
        this.exportacoes = exportacoes;
        this.armazenamento = armazenamento;
        this.gerador = gerador;
        this.limites = limites;
        this.vagas = new Semaphore(limites.concorrencia());
        this.processos = Executors.newFixedThreadPool(limites.concorrencia(),
                Thread.ofPlatform().daemon().name("faturas-relatorio-", 0).factory());
    }

    @Scheduled(fixedDelayString = "${faturas.exportacoes.poll-ms:4000}")
    public void processarFila() {
        for (int i = 0; i < limites.concorrencia(); i++) {
            if (!vagas.tryAcquire()) break;
            boolean despachado = false;
            try {
                var reserva = exportacoes.reservar();
                if (reserva.isEmpty()) break;
                processos.execute(() -> {
                    try {
                        processar(reserva.get());
                    } finally {
                        vagas.release();
                    }
                });
                despachado = true;
            } finally {
                if (!despachado) vagas.release();
            }
        }
    }

    void processar(ExportacoesService.Reserva reserva) {
        Path provisoria = null;
        Instant geracao = Instant.now();
        // Reserva alguns minutos para enviar o ficheiro sem ocupar uma transação SQL.
        Instant limite = geracao.plus(limites.reservaMinutos(), ChronoUnit.MINUTES).minusSeconds(Math.min(180, limites.reservaMinutos() * 15L));
        try {
            LoteContabilistico dados = exportacoes.dados(reserva, geracao);
            provisoria = Files.createTempFile("proact-faturas-", "." + reserva.formato().extensao());
            try (var stream = Files.newOutputStream(provisoria)) {
                gerador.gerar(reserva.formato(), dados, stream, limites.maxBytes(), limite);
            }
            String chave = "relatorios/" + reserva.empresa() + "/" + reserva.id() + "/" + reserva.token()
                    + "." + reserva.formato().extensao();
            armazenamento.guardarRelatorio(chave, reserva.formato().tipo(), provisoria);
            exportacoes.concluir(reserva, chave, geracao);
        } catch (GeradorRelatorios.LimiteAtingido erro) {
            exportacoes.falhar(reserva, "LIMITE_TAMANHO");
        } catch (GeradorRelatorios.OriginalInvalido erro) {
            exportacoes.falhar(reserva, "INTEGRIDADE_ORIGINAL");
        } catch (DocumentStorageService.StorageException erro) {
            exportacoes.falhar(reserva, "ARMAZENAMENTO_INDISPONIVEL");
        } catch (AccessDeniedException erro) {
            exportacoes.falhar(reserva, "AUTORIZACAO_REVOGADA");
        } catch (InterruptedIOException erro) {
            exportacoes.falhar(reserva, "PRAZO_PROCESSAMENTO");
        } catch (IOException | RuntimeException erro) {
            log.warn("Falha na geração de exportação de faturas: {}", erro.getClass().getSimpleName());
            exportacoes.falhar(reserva, "PROCESSAMENTO_INDISPONIVEL");
        } finally {
            if (provisoria != null) {
                try {
                    Files.deleteIfExists(provisoria);
                } catch (IOException e) {
                    log.warn("Não foi possível remover um relatório temporário da exportação de faturas.");
                }
            }
        }
    }

    @PreDestroy
    @Override public void close() { processos.shutdownNow(); }
}
