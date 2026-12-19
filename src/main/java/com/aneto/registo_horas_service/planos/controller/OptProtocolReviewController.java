package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/planos/protocolos/opt")
@ConditionalOnProperty(name = "training.opt.professional-preview", havingValue = "true")
@RequiredArgsConstructor
public class OptProtocolReviewController {
    private final ProtocolRegistry registry;
    private final OptPhasePolicy policy;
    private final PhaseTransitionService transitions;
    private final TrainingExecutionAuthorization authorization;

    public record TransitionRequest(String currentProtocolId, @NotBlank String requestedProtocolId,
                                    @NotNull @Valid OptPhasePolicy.Readiness readiness) {}

    @GetMapping
    public List<ProtocolRegistry.Rule> rules(Authentication auth) {
        authorization.requireSpecialist(auth);
        return registry.rules();
    }

    @PostMapping("/validate")
    public OptPhasePolicy.Result validate(@Valid @RequestBody OptPhasePolicy.Assessment assessment, Authentication auth) {
        authorization.requireSpecialist(auth);
        return policy.assess(assessment);
    }

    @PostMapping("/transition")
    public PhaseTransitionService.Decision transition(@Valid @RequestBody TransitionRequest request, Authentication auth) {
        authorization.requireSpecialist(auth);
        return transitions.assess(request.currentProtocolId(), request.requestedProtocolId(), request.readiness());
    }
}
