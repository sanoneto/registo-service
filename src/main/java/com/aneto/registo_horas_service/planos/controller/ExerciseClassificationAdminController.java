package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft;
import com.aneto.registo_horas_service.planos.modelos.ExerciseClassificationProposal;
import com.aneto.registo_horas_service.planos.service.ExerciseClassificationService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/planos/exercicios/admin/classification")
@RequiredArgsConstructor
public class ExerciseClassificationAdminController {
    private final ExerciseClassificationService service;
    private final TrainingExecutionAuthorization authorization;

    public record ImportBatch(@NotEmpty @Size(max = 20) List<@NotNull @Valid ExerciseClassificationDraft> proposals,
                              @Size(max = 60) String version) {}
    public record GenerateBatch(@NotEmpty @Size(max = 20) Set<@NotNull @PositiveOrZero Long> ids) {}
    public record Rejection(@NotBlank @Size(max = 500) String reason) {}

    @GetMapping("/progress")
    public ExerciseClassificationService.Progress progress(Authentication auth) {
        reviewer(auth);
        return service.progress();
    }

    @GetMapping("/sources")
    public Map<String, ExerciseClassificationService.Evidence> sources(Authentication auth) {
        reviewer(auth);
        return ExerciseClassificationService.SOURCES;
    }

    @GetMapping("/{exerciseId}")
    public ResponseEntity<ExerciseClassificationProposal> latest(@PathVariable long exerciseId, Authentication auth) {
        reviewer(auth);
        return ResponseEntity.of(service.latest(exerciseId));
    }

    @PostMapping("/pilot")
    public List<ExerciseClassificationProposal> importPilot(@RequestBody @Valid ImportBatch batch, Authentication auth) {
        return service.importPilot(batch.proposals(), batch.version(), admin(auth));
    }

    @PostMapping("/generate")
    public List<ExerciseClassificationProposal> generate(@RequestBody @Valid GenerateBatch batch, Authentication auth) {
        return service.generate(batch.ids(), admin(auth));
    }

    @PostMapping("/{exerciseId}/{proposalId}/reject")
    public ExerciseClassificationProposal reject(@PathVariable long exerciseId, @PathVariable long proposalId,
                                                  @RequestBody @Valid Rejection rejection, Authentication auth) {
        return service.reject(exerciseId, proposalId, rejection.reason(), reviewer(auth));
    }

    private String reviewer(Authentication auth) {
        String actor = authorization.requireIdentity(auth);
        if (!authorization.hasRole(auth, "ADMIN") && !authorization.hasRole(auth, "ESPECIALISTA")) {
            throw new AccessDeniedException("A consulta de propostas exige uma conta autorizada.");
        }
        return actor;
    }

    private String admin(Authentication auth) {
        String actor = authorization.requireIdentity(auth);
        if (!authorization.hasRole(auth, "ADMIN")) throw new AccessDeniedException("Só administradores podem gerir a classificação.");
        return actor;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",
                java.util.Objects.toString(ex.getReason(), "Proposta não encontrada.")));
    }
}
