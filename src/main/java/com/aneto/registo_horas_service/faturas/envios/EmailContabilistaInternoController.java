package com.aneto.registo_horas_service.faturas.envios;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/internal/faturas/email")
@RequiredArgsConstructor
public class EmailContabilistaInternoController {
    public static final String CHAVE = "X-Proact-Email-Key";
    private final OutboxContabilistaService outbox;
    private final ProvasContabilista provas;

    @PostMapping("/{id}/reclamar")
    public ResponseEntity<OutboxContabilistaService.Envelope> reclamar(@PathVariable UUID id,
                                    @RequestHeader(value = CHAVE, required = false) String chave) {
        provas.exigirInterno(chave);
        return outbox.reclamar(id, Instant.now()).map(EnviosContabilistaController::resposta)
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(org.springframework.http.CacheControl.noStore()).build());
    }

    @PostMapping("/{id}/resultado")
    public ResponseEntity<Void> resultado(@PathVariable UUID id, @RequestHeader(value = CHAVE, required = false) String chave,
                                          @RequestBody OutboxContabilistaService.Resultado pedido) {
        provas.exigirInterno(chave);
        outbox.resultado(id, pedido, Instant.now());
        return EnviosContabilistaController.vazio();
    }

    @PostMapping("/evento")
    public ResponseEntity<Void> evento(@RequestHeader(value = CHAVE, required = false) String chave,
                                        @RequestBody OutboxContabilistaService.Evento pedido) {
        provas.exigirInterno(chave);
        outbox.evento(pedido, Instant.now());
        return EnviosContabilistaController.vazio();
    }
}
