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

@RequiredArgsConstructor
abstract class HistoryObservations {
    protected final TrainingHistoryService history;

    @GetMapping("/versao")
    public Map<String, String> version(@PathVariable UUID planId, Authentication actor) {
        return Map.of("planVersion", history.planVersion(planId, actor));
    }

    @PutMapping("/{sessionKey}")
    public TrainingHistory.Session save(@PathVariable UUID planId, @PathVariable UUID sessionKey,
                                        @Valid @RequestBody TrainingHistory.Submission submission, Authentication actor) {
        return history.record(planId, sessionKey, submission, actor);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> responseStatus(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", Objects.toString(ex.getReason(), "Pedido indisponível.")));
    }
}
