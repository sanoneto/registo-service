package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/training/opt")
@PreAuthorize("hasAnyRole('ADMIN','ESPECIALISTA','ESTAGIARIO','USER')")
@RequiredArgsConstructor
public class OptRecommendationController {
    private final Optional<PrescriptionGeneration> generation;
    private final TrainingExecutionAuthorization authorization;
    private final ProfileValidationService validation;
    private final PlanoRepository plans;

    // Older clients cannot identify a plan. Retain the original, narrower scope.
    @GetMapping(value="/association-clients", params="!planId")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public List<PlanoRepository.AssignedPractitioner> assignedAssociationClients(Authentication actor) {
        return practitioners(actor);
    }

    @GetMapping(value="/association-clients", params="planId")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public org.springframework.http.ResponseEntity<List<PlanoRepository.AssociationClient>> associationClients(
            @RequestParam UUID planId, Authentication actor) {
        authorization.requireSpecialist(actor);
        var plan = authorization.loadPlan(planId, false);
        if (!authorization.isAssignedSpecialist(plan, actor)
                || !plans.eligibleSpecialist(UUID.fromString(authorization.requireIdentity(actor))))
            throw authorization.inaccessiblePlan();
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(plans.associationClients());
    }

    @GetMapping("/practitioners")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public List<PlanoRepository.AssignedPractitioner> practitioners(Authentication actor) {
        authorization.requireSpecialist(actor);
        return plans.assignedPractitioners(authorization.requireIdentity(actor));
    }

    private PrescriptionGeneration engine() {
        return generation.orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "V1_GENERATOR_UNAVAILABLE"));
    }

    @GetMapping("/options")
    public Map<String, Set<String>> options(Authentication actor) {
        authorization.requireIdentity(actor);
        return engine().goalOptions();
    }

    @PostMapping("/recommendation")
    public PrescriptionGeneration.Recommendation recommend(@RequestBody UserProfileRequest profile, Authentication actor) {
        String owner = authorization.requireIdentity(actor);
        authorization.prepareRecipient(profile, actor);
        String requested = profile.getStudentUsername();
        if (requested != null && !requested.isBlank() && !authorization.matchesActor(requested, actor)) {
            if (!authorization.canManagePlans(actor)) throw authorization.inaccessiblePlan();
            owner = requested;
        }
        profile.setProtocol(null);
        validation.validate(profile, true);
        return engine().recommend(profile, owner, actor);
    }
}