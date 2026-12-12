package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.Context;
import com.aneto.registo_horas_service.planos.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/v1/planos")
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.ai-personalization.preview", havingValue = "true")
public class AiPersonalizationController {
    private final ControlledAiPersonalizationService service;
    private final TrainingExecutionAuthorization authorization;
    private final TrainingHistoryService history;
    private final TrainingProgressionService progression;
    private final boolean progressionEnabled;

    public AiPersonalizationController(ControlledAiPersonalizationService service, TrainingExecutionAuthorization authorization,
                                       TrainingHistoryService history, TrainingProgressionService progression,
                                       @Value("${training.progression.preview:false}") boolean progressionEnabled) {
        this.service = service;
        this.authorization = authorization;
        this.history = history;
        this.progression = progression;
        this.progressionEnabled = progressionEnabled;
    }

    public record Request(@NotNull @Valid Context context, @NotNull Style style, boolean explain) {}

    @PostMapping("/prescricao-inteligente/personalizacao")
    public Outcome preview(@Valid @RequestBody Request request, Authentication actor) {
        authorization.requireSpecialist(actor);
        return service.generate(request.context(), request.style(), request.explain());
    }

    @PostMapping("/{planId}/historico-estruturado/personalizacao")
    public ProgressionOutcome fromHistory(@PathVariable UUID planId, @Valid @RequestBody Request request, Authentication actor) {
        if (!progressionEnabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        authorization.requireSpecialist(actor);
        String version = history.planVersion(planId, actor);
        var evaluation = progression.evaluate(planId, request.context(), actor);
        var original = evaluation.preview();
        var personalized = service.personalize(evaluation.context(), original.prescription(),
                request.style(), request.explain(), false);
        if (!version.equals(history.planVersion(planId, actor))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A versão da prescrição mudou.");
        }
        var guidance = original.recommendations().stream().map(recommendation -> switch (recommendation.decision().action()) {
            case HOLD -> "Mantém a dose enquanto recolhes observações comparáveis.";
            case INCREASE_REPS -> "O motor identificou margem para ajustar as repetições dentro da dose validada.";
            case DELOAD -> "A resposta ao treino levou o motor a propor uma redução temporária da dose.";
            case SUSPEND -> "O motor suspendeu esta proposta e encaminhou para avaliação profissional.";
            case LOAD_REVIEW, VOLUME_REVIEW, TECHNIQUE_REVIEW, REGRESSION_REVIEW ->
                    "O motor identificou um ajuste para revisão profissional antes de aplicar.";
        }).distinct().toList();
        if (personalized.state() == State.BASELINE_CHANGED) {
            original = new TrainingProgressionService.Preview(original.recovery(), original.transition(),
                    personalized.prescription(), original.recommendations(), false);
        }
        return new ProgressionOutcome(original, personalized, guidance);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> responseStatus(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", Objects.toString(ex.getReason(), "Pedido indisponível.")));
    }
}
