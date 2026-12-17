package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.service.PrescriptionGeneration;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/planos")
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.persistence", havingValue = "true")
@RequiredArgsConstructor
public class DevPrescriptionReviewerController {
    private final PrescriptionGeneration generation;
    private final com.aneto.registo_horas_service.planos.service.DemoReviewerAssignment demo;

    @GetMapping("/{id}/dev-prescription/options")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public java.util.List<PrescriptionGeneration.Option> options(@PathVariable UUID id, Authentication actor) {
        return generation.options(id, actor);
    }

    @PostMapping("/{id}/dev-prescription/timing")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public java.util.Map<java.time.DayOfWeek,com.aneto.registo_horas_service.planos.dto.Prescription.Duration> timing(
            @PathVariable UUID id, @RequestBody @jakarta.validation.Valid PrescriptionGeneration.Revision request,
            Authentication actor) {
        return generation.previewTimes(id,request,actor);
    }

    @PutMapping("/{id}/dev-prescription")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse revise(
            @PathVariable UUID id, @RequestBody @jakarta.validation.Valid PrescriptionGeneration.Revision request,
            Authentication actor) {
        return generation.revise(id, request, actor);
    }

    @PutMapping("/{id}/dev-reviewer/{reviewer}")
    @PreAuthorize("hasRole('ADMIN')")
    public PlanoResponseDTO assign(@PathVariable UUID id, @PathVariable UUID reviewer, Authentication actor) {
        return demo.assignDemoReviewer(id, reviewer, actor);
    }
}
