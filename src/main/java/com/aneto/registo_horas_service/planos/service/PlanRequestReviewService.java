package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.repository.PlanoDadosRepository;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** A devolução circula o questionário do mesmo pedido, nunca uma prescrição já gerada. */
@Service
@RequiredArgsConstructor
@Transactional
public class PlanRequestReviewService {
    private final PlanoRepository plans;
    private final PlanoDadosRepository contents;
    private final TrainingRightRepository rights;
    private final TrainingExecutionAuthorization authorization;
    private final ProfileValidationService validation;
    private final ObjectMapper json;

    private record Pending(Plano plan, PlanoDados row, ObjectNode content) {}

    private Pending pending(UUID id, Authentication actor, boolean specialist) {
        String subject = authorization.requireIdentity(actor);
        if (specialist) {
            authorization.requireSpecialist(actor);
            if (!plans.eligibleSpecialist(UUID.fromString(subject))) throw authorization.inaccessiblePlan();
        } else if (!authorization.hasRole(actor, "USER") && !authorization.hasRole(actor, "ESTAGIARIO")) {
            throw authorization.inaccessiblePlan();
        }
        var plan = plans.findForUpdate(id).orElseThrow(authorization::inaccessiblePlan);
        UUID client = plan.getClienteId();
        if (client == null || !plan.isContaAssociada() || !client.toString().equals(plan.getNomeAluno())
                || !subject.equals(specialist ? plan.getEspecialista() : client.toString())
                || plan.getEstadoPlano() != EstadoPlano.ATIVO || plan.getEstadoPedido() != EstadoPedido.PENDENTE
                || plan.getAprovadoEm() != null || plan.getAprovadoPor() != null || plan.getLink() == null
                || plan.getDataFim() != null && plan.getDataFim().isBefore(PlanLifecycleService.today())
                || plans.accessState(id).filter(state -> !"ACTIVE".equals(state)).isPresent()) {
            throw authorization.inaccessiblePlan();
        }
        var row = contents.findRequestForUpdate(plan.getLink()).orElseThrow(authorization::inaccessiblePlan);
        if (!(row.getDados() instanceof ObjectNode data)
                || !"AGUARDA_REVISAO".equals(data.path("validationStatus").asText())
                || !client.toString().equals(data.path("userProfile").path("studentUsername").asText())
                || !data.path("plan").isArray() || !data.path("plan").isEmpty()
                || !data.path("clinicalPlan").isEmpty() || data.hasNonNull("deterministicPrescription")
                || data.hasNonNull("clinicalReview")) throw authorization.inaccessiblePlan();
        var returned = data.path("requestReturn");
        if (specialist ? data.has("requestReturn")
                : !subject.equals(returned.path("client").asText())
                    || !returned.path("specialist").asText().equals(plan.getEspecialista())) {
            throw authorization.inaccessiblePlan();
        }
        return new Pending(plan, row, data.deepCopy());
    }

    private void archive(Pending request, Authentication actor) {
        if (rights.archive(request.plan.getClienteId(), request.plan.getId(), UUID.fromString(actor.getName()),
                UUID.randomUUID()) != 1) throw new IllegalStateException("Não foi possível preservar o pedido.");
    }

    public UserProfileRequest read(UUID id, Authentication actor) {
        var request = pending(id, actor, authorization.hasRole(actor, "ESPECIALISTA"));
        return json.convertValue(request.content.get("userProfile"), UserProfileRequest.class);
    }

    public void returnForChanges(UUID id, String feedback, Authentication actor) {
        var request = pending(id, actor, true);
        if (feedback == null || feedback.isBlank() || feedback.length() > 500
                || feedback.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r')) {
            throw new IllegalArgumentException("Indique o motivo da devolução em texto simples até 500 caracteres.");
        }
        archive(request, actor);
        request.content.putObject("requestReturn")
                .put("client", request.plan.getClienteId().toString()).put("specialist", actor.getName())
                .put("at", Instant.now().toString()).put("feedback", feedback.strip());
        request.row.setDados(request.content);
    }

    public void resubmit(UUID id, UserProfileRequest profile, Authentication actor) {
        var request = pending(id, actor, false);
        validation.validateClientRequest(profile);
        if (profile.getRequestedSpecialistId() != null
                && !profile.getRequestedSpecialistId().toString().equals(request.plan.getEspecialista())) {
            throw authorization.inaccessiblePlan();
        }
        profile.setRequestedSpecialistId(null);
        profile.setStudentUsername(actor.getName());
        profile.setStudentName(null);
        profile.setAlunoTempId(null);
        profile.setProtocol(null);
        archive(request, actor);
        request.content.remove("requestReturn");
        request.content.set("userProfile", json.valueToTree(profile));
        request.row.setDados(request.content);
        request.plan.setObjetivo(profile.getObjective());
    }
}
