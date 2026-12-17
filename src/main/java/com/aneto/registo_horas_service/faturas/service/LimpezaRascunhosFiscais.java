package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.repository.DocumentoFaturaRepository;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Duration;

@Component
@RequiredArgsConstructor
public class LimpezaRascunhosFiscais {
    private final DocumentoFaturaRepository documentos;
    private final DocumentStorageService armazenamento;

    @Scheduled(fixedDelayString = "${faturas.limpeza.intervalo-ms:5000}")
    @Transactional
    public void limpar() {
        documentos.proximoParaLimpar().ifPresent(documento -> {
            try {
                armazenamento.eliminarRascunho(documento.getChave());
                documento.concluirLimpeza();
            } catch (DocumentStorageService.StorageException erro) {
                documento.adiarLimpeza(Instant.now().plus(Duration.ofMinutes(2)));
            }
        });
    }
}
