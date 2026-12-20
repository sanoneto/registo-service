package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository.AccessNotice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.ZoneId;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CommercialAccessNotices {
    private final PlanoRepository plans;
    private final PlanoNotificacaoService notifications;
    private final TransactionTemplate transactions;

    @Scheduled(cron = "0 0 2 * * *", zone = "Europe/Lisbon")
    public void dispatch() {
        for (AccessNotice due : plans.dueAccessNotices()) {
            try {
                // Commit the unique reservation before any irreversible channel operation.
                Plano message = transactions.execute(tx -> prepare(due));
                if (message == null) continue;
                if (due.getDaysBefore() == 0) notifications.notificarAcessoExpirado(message);
                else notifications.notificarPlanoPrestesATerminar(message, due.getDaysBefore());
            } catch (RuntimeException failure) {
                log.error("Falha no aviso comercial para plano {} ({})", due.getPlanId(), failure.getClass().getSimpleName());
            }
        }
    }

    private Plano prepare(AccessNotice due) {
        Plano plan = plans.findById(due.getPlanId()).orElse(null);
        if (plan == null || plan.isFechado()) return null;
        if (plans.claimNotice(plan.getId(), due.getExpiry(), due.getDaysBefore()) != 1) return null;
        // Notification-only copy. Never set commercial dates on the managed training cycle.
        Plano message = new Plano();
        message.setId(plan.getId());
        message.setNomeAluno(plan.getNomeAluno());
        message.setObjetivo(plan.getObjetivo());
        message.setContaAssociada(plan.isContaAssociada());
        message.setEspecialista(username(plan.getEspecialista()));
        message.setDataFim(due.getExpiry().atZone(ZoneId.of("Europe/Lisbon")).toLocalDate());
        return message;
    }

    private String username(String value) {
        if (value == null || !value.matches("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) return value;
        return plans.notificationUsername(UUID.fromString(value)).orElse(null);
    }
}
