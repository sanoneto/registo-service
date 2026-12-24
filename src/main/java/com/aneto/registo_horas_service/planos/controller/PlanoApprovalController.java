package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingPlanService;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/training/plan/{planId}")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ESPECIALISTA')")
@Transactional
public class PlanoApprovalController {
    private final PlanoRepository plans;
    private final TrainingExecutionAuthorization authorization;

    private final TrainingPlanService trainingPlans;

    private PlanoResponseDTO owned(UUID id, Authentication auth) {
        var dto=authorization.loadPlan(id,true);
        authorization.requireIdentity(auth);
        if (!authorization.isAssignedSpecialist(dto,auth)) throw authorization.inaccessiblePlan();
        return dto;
    }

    @PutMapping("/associar-conta")
    public java.util.Map<String,String> associate(@PathVariable UUID planId,@RequestParam UUID clienteId,
            @RequestParam boolean suitabilityConfirmed,Authentication auth) {
        var dto=owned(planId,auth);
        if (!suitabilityConfirmed || plans.assignedPractitioners(auth.getName()).stream()
                .noneMatch(client -> clienteId.equals(client.getPublicId())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!clienteId.equals(dto.getClienteId())) {
            if (plans.accessState(planId).isPresent() && !clienteId.toString().equals(dto.getNomeAluno()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Verifique o vínculo comercial");
            // Mantém a validação da prescrição e invalida a revisão clínica do titular anterior.
            trainingPlans.associarPlanoAConta(planId.toString(), clienteId.toString());
            plans.findForUpdate(planId).orElseThrow().setClienteId(clienteId);
        }
        return java.util.Map.of("message","Associação confirmada");
    }

    @PostMapping("/aprovar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable UUID planId,@RequestParam UUID clienteId,Authentication auth) {
        var dto=owned(planId,auth);
        if (!dto.isContaAssociada() || !clienteId.equals(dto.getClienteId()) || plans.clientName(clienteId).isEmpty()
                || !"FINALIZADO".equals(dto.getEstadoPedido()))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        authorization.requirePublishable(dto);
        var plan=plans.findForUpdate(planId).orElseThrow();
        if (plan.getAprovadoEm()==null) {
            plan.setAprovadoPor(UUID.fromString(auth.getName()));
            plan.setAprovadoEm(Instant.now());
        }
    }
}
