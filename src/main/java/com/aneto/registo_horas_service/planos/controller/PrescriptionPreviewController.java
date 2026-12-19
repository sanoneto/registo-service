package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.Prescription;
import com.aneto.registo_horas_service.planos.service.PrescriptionOrchestrator;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/planos/prescricao-inteligente")
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.preview", havingValue = "true")
@RequiredArgsConstructor
public class PrescriptionPreviewController {
    private final PrescriptionOrchestrator prescriptions;
    private final TrainingExecutionAuthorization authorization;

    public record ManualChange(@NotNull @Valid Prescription.Context context, @NotNull @Valid Prescription.Plan plan) {}

    @PostMapping("/preview")
    public Prescription.Result preview(@Valid @RequestBody Prescription.Context context, Authentication auth) {
        authorization.requireSpecialist(auth);
        return prescriptions.generate(context);
    }

    @PostMapping("/validate")
    public Prescription.Result validate(@Valid @RequestBody ManualChange change, Authentication auth) {
        authorization.requireSpecialist(auth);
        return prescriptions.validateManual(change.context(), change.plan());
    }
}
