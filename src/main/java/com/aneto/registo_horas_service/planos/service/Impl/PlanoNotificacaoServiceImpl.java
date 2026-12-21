package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.ContactoRemotoDTO;
import com.aneto.registo_horas_service.planos.dto.EmailQueuePayload;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.service.PlanoNotificacaoService;
import com.aneto.registo_horas_service.planos.service.TelegramBotService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PlanoNotificacaoServiceImpl implements PlanoNotificacaoService {

    private static final Logger log = LoggerFactory.getLogger(PlanoNotificacaoServiceImpl.class);
    private static final DateTimeFormatter DATA_PT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TelegramBotService telegramBotService;
    private final WebClient targetServiceWebClient;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.queue.email:email.queue}")
    private String emailQueueName;

    @Value("${internal.api-key:}")
    private String internalApiKey;

    @Override
    public void notificarPlanoFechado(Plano plano) {
        enviarFim(plano, false);
    }

    @Override
    public void notificarAcessoExpirado(Plano plano) {
        enviarFim(plano, true);
    }

    private void enviarFim(Plano plano, boolean comercial) {
        String dataFimFmt = plano.getDataFim() != null ? plano.getDataFim().format(DATA_PT) : "N/D";
        String especialista = (plano.getEspecialista() != null && !plano.getEspecialista().isBlank())
                ? plano.getEspecialista()
                : "Sem Especialista";

        String msgTelegram = (comercial ? "🔒 *ACESSO EXPIRADO*\n\n" : "🔒 *PLANO FECHADO (EXPIRADO)*\n\n") +
                "• *Aluno:* " + plano.getNomeAluno() + "\n" +
                "• *Objetivo:* " + plano.getObjetivo() + "\n" +
                "• *Especialista:* " + especialista + "\n" +
                "• *Validade terminou em:* " + dataFimFmt + "\n" +
                "• *ID:* `" + plano.getId() + "`\n\n" +
                "_Acede a Gestão de Planos para reativar após pagamento._";

        String textoEmailGestao = "O plano abaixo expirou em " + dataFimFmt + (comercial ? ". O ciclo de treino mantém-se.\n\n" : " e passou automaticamente para FECHADO:\n\n") +
                "• Aluno: " + plano.getNomeAluno() + "\n" +
                "• Objetivo: " + plano.getObjetivo() + "\n" +
                "• Especialista: " + especialista + "\n" +
                "• ID do plano: " + plano.getId();

        notificarGestores(plano, msgTelegram, (comercial ? "Acesso expirado: " : "Plano fechado por fim de validade: ") + plano.getNomeAluno(), textoEmailGestao);

        if (plano.isContaAssociada() && plano.getNomeAluno() != null && !plano.getNomeAluno().isBlank()) {
            ContactoRemotoDTO aluno = buscarContacto(plano.getNomeAluno());
            if (aluno != null) {
                if (aluno.telegramChatId() != null && !aluno.telegramChatId().isBlank()) {
                    String msgAluno = "⏳ *O teu plano ProAct terminou*\n\n" +
                            "A validade do teu plano (" + plano.getObjetivo() + ") terminou em *" + dataFimFmt + "*.\n" +
                            "Fala com o teu especialista para renovar a mensalidade.";
                    telegramBotService.enviarMensagemSimples(aluno.telegramChatId(), msgAluno);
                }
                if (aluno.email() != null && !aluno.email().isBlank()) {
                    String textoAluno = "A validade do seu plano de treino (" + plano.getObjetivo() + ") terminou no dia " + dataFimFmt + ".\n" +
                            "Contacte o seu especialista no ProAct para renovar a subscrição e reativar o acesso ao plano.";
                    publicarEmail(plano.getNomeAluno(), aluno.email(), "A validade do seu plano terminou", textoAluno, "CLIENT");
                }
            }
        }
    }

    @Override
    public void notificarPlanoPrestesATerminar(Plano plano, long diasRestantes) {
        if (diasRestantes != 5 && diasRestantes != 1) {
            return;
        }

        String dataFimFmt = plano.getDataFim() != null ? plano.getDataFim().format(DATA_PT) : "N/D";
        String labelDias = diasRestantes == 1 ? "1 dia" : diasRestantes + " dias";

        String msgTelegram = "⚠️ *PLANO PRESTES A TERMINAR (" + labelDias.toUpperCase() + ")*\n\n" +
                "• *Aluno:* " + plano.getNomeAluno() + "\n" +
                "• *Objetivo:* " + plano.getObjetivo() + "\n" +
                "• *Data de fim:* " + dataFimFmt;

        String textoEmailGestao = "Aviso de expiração próxima (" + labelDias + "):\n\n" +
                "• Aluno: " + plano.getNomeAluno() + "\n" +
                "• Objetivo: " + plano.getObjetivo() + "\n" +
                "• Data de fim: " + dataFimFmt;

        notificarGestores(plano, msgTelegram, "Plano expira em " + labelDias + ": " + plano.getNomeAluno(), textoEmailGestao);

        if (plano.isContaAssociada() && plano.getNomeAluno() != null) {
            ContactoRemotoDTO aluno = buscarContacto(plano.getNomeAluno());
            if (aluno != null && aluno.email() != null && !aluno.email().isBlank()) {
                String textoAluno = "O seu plano de treino (" + plano.getObjetivo() + ") termina dentro de " + labelDias + " (dia " + dataFimFmt + ").\n" +
                        "Fale com o seu especialista para garantir a continuidade sem interrupções.";
                publicarEmail(plano.getNomeAluno(), aluno.email(), "O seu plano termina em " + labelDias, textoAluno, "CLIENT");
            }
        }
    }

    private void notificarGestores(Plano plano, String msgTelegram, String assuntoEmail, String textoEmail) {
        Map<String, ContactoRemotoDTO> destinatarios = new LinkedHashMap<>();

        for (ContactoRemotoDTO admin : buscarAdmins()) {
            if (admin.username() != null) {
                destinatarios.put(admin.username().toLowerCase(), admin);
            }
        }

        if (plano.getEspecialista() != null
                && !plano.getEspecialista().isBlank()
                && !"Sem Especialista".equalsIgnoreCase(plano.getEspecialista())) {
            ContactoRemotoDTO esp = buscarContacto(plano.getEspecialista());
            if (esp != null && esp.username() != null) {
                destinatarios.putIfAbsent(esp.username().toLowerCase(), esp);
            }
        }

        for (ContactoRemotoDTO dest : destinatarios.values()) {
            if (dest.telegramChatId() != null && !dest.telegramChatId().isBlank()) {
                try {
                    telegramBotService.enviarMensagemSimples(dest.telegramChatId(), msgTelegram);
                } catch (Exception e) {
                    log.error("[PlanoNotificacao] Erro Telegram para {}: {}", dest.username(), e.getMessage());
                }
            }
            if (dest.email() != null && !dest.email().isBlank()) {
                publicarEmail(dest.username(), dest.email(), assuntoEmail, textoEmail, "ADMIN_NOTIFICATION");
            }
        }
    }

    private void publicarEmail(String nome, String to, String subject, String message, String audience) {
        try {
            EmailQueuePayload payload = new EmailQueuePayload(
                    nome,
                    null,
                    to,
                    subject,
                    message,
                    null,
                    audience
            );
            rabbitTemplate.convertAndSend(emailQueueName, payload);
            log.info("[PlanoNotificacao] E-mail publicado na fila '{}' para {}", emailQueueName, to);
        } catch (Exception e) {
            log.error("[PlanoNotificacao] Falha ao publicar e-mail para {}: {}", to, e.getMessage());
        }
    }

    private ContactoRemotoDTO buscarContacto(String username) {
        try {
            return targetServiceWebClient.get()
                    .uri("/api/auth/notificacao-contacto/{username}", username)
                    .header("X-Internal-Key", internalApiKey)
                    .retrieve()
                    .bodyToMono(ContactoRemotoDTO.class)
                    .timeout(Duration.ofSeconds(5))
                    .block();
        } catch (Exception e) {
            log.warn("[PlanoNotificacao] Não foi possível obter contacto remoto de '{}': {}", username, e.getMessage());
            return null;
        }
    }

    private List<ContactoRemotoDTO> buscarAdmins() {
        try {
            List<ContactoRemotoDTO> lista = targetServiceWebClient.get()
                    .uri("/api/auth/admins-contacto")
                    .header("X-Internal-Key", internalApiKey)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<List<ContactoRemotoDTO>>() {})
                    .timeout(Duration.ofSeconds(5))
                    .block();
            return lista != null ? lista : List.of();
        } catch (Exception e) {
            log.warn("[PlanoNotificacao] Não foi possível obter lista de admins: {}", e.getMessage());
            return List.of();
        }
    }
}