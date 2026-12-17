package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.Prescription;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingHistoryService;
import com.aneto.registo_horas_service.planos.service.TrainingProgressionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/v1/planos/{planId}/historico-estruturado")
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.progression.preview", havingValue = "true")
public class TrainingHistoryController extends HistoryObservations {
    private final TrainingProgressionService progression;
    private final TrainingExecutionAuthorization authorization;

    public TrainingHistoryController(TrainingHistoryService history, TrainingProgressionService progression,
                                     TrainingExecutionAuthorization authorization) {
        super(history);
        this.progression = progression;
        this.authorization = authorization;
    }

    @GetMapping
    public List<TrainingHistory.Session> recent(@PathVariable UUID planId, Authentication actor) {
        return history.history(planId, actor);
    }

    @PostMapping("/progressao")
    public TrainingProgressionService.Preview preview(@PathVariable UUID planId, @Valid @RequestBody Prescription.Context request,
                                                       Authentication actor) {
        authorization.requireSpecialist(actor);
        return progression.preview(planId, request, actor);
    }
}
