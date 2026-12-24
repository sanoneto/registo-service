package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoReviewService;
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

@RestController
@RequestMapping("/api/v1/planos/exercicios/admin")
@RequiredArgsConstructor
public class ExerciseVideoReviewAdminController {
    private final ExerciseVideoReviewService service;
    private final TrainingExecutionAuthorization authorization;

    public record Review(@NotBlank @Pattern(regexp = "[0-9a-f]{32}") String referenceHash, Long revision,
                         @NotNull State state, @NotBlank @Size(max = 1000) String evidence) {}

    @GetMapping("/video-review/queue")
    public List<ExerciseVideoReviewService.Status> queue(Authentication auth) {
        reviewer(auth);
        return service.queue();
    }

    @GetMapping("/{id}/video-review")
    public ExerciseVideoReviewService.Status status(@PathVariable long id, Authentication auth) {
        reviewer(auth);
        return service.status(id);
    }

    @GetMapping("/{id}/video-review/history")
    public List<ExerciseVideoReview> history(@PathVariable long id, Authentication auth) {
        reviewer(auth);
        return service.history(id);
    }

    @PostMapping("/{id}/video-review")
    public ExerciseVideoReviewService.Status review(@PathVariable long id, @Valid @RequestBody Review request,
                                                     Authentication auth) {
        var actor = reviewer(auth);
        if (request.state() == State.CONTENT_VERIFIED && !authorization.hasRole(auth, "ESPECIALISTA")) {
            throw new AccessDeniedException("Só um especialista identificado pode confirmar o conteúdo.");
        }
        return service.record(id, request.referenceHash(), request.revision(), request.state(),
                request.evidence().strip(), actor);
    }

    private String reviewer(Authentication auth) { return reviewer(auth,authorization); }

    static String reviewer(Authentication auth,TrainingExecutionAuthorization authorization) {
        String actor = authorization.requireIdentity(auth);
        if (!authorization.hasRole(auth, "ADMIN") && !authorization.hasRole(auth, "ESPECIALISTA")) {
            throw new AccessDeniedException("A revisão de vídeos exige uma conta autorizada.");
        }
        return actor;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",
                java.util.Objects.toString(ex.getReason(), "Exercício não encontrado.")));
    }
}
