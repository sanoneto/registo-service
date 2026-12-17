package com.aneto.registo_horas_service.faturas.envios;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "faturas.envios", name = "worker-enabled", havingValue = "true")
public class AgendaContabilista {
    private final EnvioContabilistaService envios;
    private final EnviosStore store;
    private final OutboxContabilistaService outbox;
    private final RabbitTemplate rabbit;

    @Scheduled(fixedDelayString = "${faturas.envios.outbox-ms:5000}")
    public void publicar() {
        for (var id : outbox.reservarPublicacoes(Instant.now())) {
            try {
                rabbit.convertAndSend(OutboxContabilistaService.EXCHANGE, OutboxContabilistaService.ROTA, id.toString());
            } catch (AmqpException erro) {
                log.warn("Publicação contabilística indisponível. O estado persistido permite retomar.");
                break;
            }
        }
    }

    @Scheduled(fixedDelayString = "${faturas.envios.preparacao-ms:15000}")
    public void preparar() { envios.prepararFila(Instant.now()); }

    @Scheduled(cron = "${faturas.envios.cron:0 */15 * * * *}", zone = "Europe/Lisbon")
    public void planear() {
        var agora = Instant.now();
        for (var config : store.automaticas()) {
            try {
                envios.planear(config.getEmpresaId(), agora);
            } catch (RuntimeException erro) {
                log.warn("Preparação contabilística automática adiada: {}", erro.getClass().getSimpleName());
            }
        }
    }
}
