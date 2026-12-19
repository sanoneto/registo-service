package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Equipment;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogChange;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.Relation;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService.*;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/planos/exercicios/admin")
@RequiredArgsConstructor
public class ExerciseMetadataAdminController {
    private final ExerciseMetadataService service;
    private final TrainingExecutionAuthorization authorization;

    public record Proposal(@NotNull @PositiveOrZero Long revision, @NotNull @Valid ExerciseMetadata metadata,
                           @NotNull @Size(max = 30) Set<@NotNull @Valid Relation> relations,
                           @NotNull ProposalSource source, @NotBlank @Size(max = 500) String note) {}
    public record Review(@NotNull @PositiveOrZero Long revision, @NotNull State decision,
                         @NotBlank @Size(max = 500) String justification) {}
    public record Context(@NotNull Set<@NotNull Equipment> equipment,
                          @NotNull @Size(max = 30) Set<@NotBlank @Size(max = 40) String> conditions) {}

    @GetMapping("/schema")
    public Map<String, Enum<?>[]> schema(Authentication auth) {
        requireReviewer(auth);
        return Map.ofEntries(
                Map.entry("muscles", ExerciseMetadata.Muscle.values()),
                Map.entry("patterns", ExerciseMetadata.Pattern.values()),
                Map.entry("planes", ExerciseMetadata.Plane.values()),
                Map.entry("equipment", ExerciseMetadata.Equipment.values()),
                Map.entry("levels", ExerciseMetadata.Level.values()),
                Map.entry("laterality", ExerciseMetadata.Laterality.values()),
                Map.entry("contractions", ExerciseMetadata.Contraction.values()),
                Map.entry("articulation", ExerciseMetadata.Articulation.values()),
                Map.entry("optPhases", ExerciseMetadata.OptPhase.values()),
                Map.entry("goals", ExerciseMetadata.Goal.values()),
                Map.entry("functionalCapacity", ExerciseMetadata.Capacity.values()),
                Map.entry("restrictionActions", ExerciseMetadata.RestrictionAction.values()),
                Map.entry("relations", com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind.values())
        );
    }

    @GetMapping
    public List<Summary> list(@RequestParam(required = false) State state,
                              @RequestParam(required = false) String search,
                              @RequestParam(defaultValue = "false") boolean flaggedOnly, Authentication auth) {
        requireReviewer(auth);
        return service.list(state, search, flaggedOnly);
    }

    @GetMapping("/{id}")
    public Entry detail(@PathVariable long id, Authentication auth) {
        requireReviewer(auth);
        return service.detail(id);
    }

    @GetMapping("/{id}/history")
    public Page<ExerciseCatalogChange> history(@PathVariable long id, @RequestParam(defaultValue = "0") int page,
                                               Authentication auth) {
        requireReviewer(auth);
        return service.history(id, PageRequest.of(Math.max(0, page), 20));
    }

    @PutMapping("/{id}/proposal")
    public Entry propose(@PathVariable long id, @Valid @RequestBody Proposal request, Authentication auth) {
        return service.propose(id, request.revision(), request.metadata(), request.relations(), request.source(),
                request.note(), requireReviewer(auth));
    }

    @PostMapping("/{id}/review")
    public Entry review(@PathVariable long id, @Valid @RequestBody Review request, Authentication auth) {
        var actor = requireReviewer(auth);
        if (request.decision() == State.VERIFIED && !authorization.hasRole(auth, "ESPECIALISTA")) {
            throw new AccessDeniedException("A verificação requer um especialista identificado.");
        }
        return service.review(id, request.revision(), request.decision(), request.justification(), actor);
    }

    @PostMapping("/{id}/eligibility")
    public Eligibility check(@PathVariable long id, @Valid @RequestBody Context request, Authentication auth) {
        requireReviewer(auth);
        return service.check(id, request.equipment(), request.conditions());
    }

    private String requireReviewer(Authentication auth) {
        String actor = authorization.requireIdentity(auth);
        if (!authorization.hasRole(auth, "ADMIN") && !authorization.hasRole(auth, "ESPECIALISTA")) {
            throw new AccessDeniedException("A classificação exige uma conta de administração ou de especialista.");
        }
        return actor;
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String, String> conflictingRevision() {
        return Map.of("message", "A classificação mudou. Volte a carregar o exercício.");
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    org.springframework.http.ResponseEntity<Map<String, String>> responseStatus(org.springframework.web.server.ResponseStatusException ex) {
        return org.springframework.http.ResponseEntity.status(ex.getStatusCode())
                .body(Map.of("message", java.util.Objects.toString(ex.getReason(), "Exercício não encontrado.")));
    }
}
