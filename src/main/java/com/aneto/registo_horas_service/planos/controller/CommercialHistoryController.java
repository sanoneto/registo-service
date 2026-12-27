package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.Prescription;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingHistoryService;
import com.aneto.registo_horas_service.planos.service.TrainingProgressionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/v1/planos/{planId}/historico-estruturado")
@Profile("(prod | production) & !dev & !test")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("${training.prescription.commercial:false} && ${training.prescription.persistence:false} && (${training.prescription.v1-only:false} || ${training.prescription.fitness-controlled:false})")
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ESPECIALISTA')")
public class CommercialHistoryController extends HistoryObservations {
    public CommercialHistoryController(TrainingHistoryService history) {
        super(history);
    }
}
