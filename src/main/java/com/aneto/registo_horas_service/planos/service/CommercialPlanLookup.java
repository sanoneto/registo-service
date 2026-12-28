package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.CommercialPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CommercialPlanLookup {
    private final TrainingExecutionAuthorization authorization;
    private final CommercialPlanRepository plans;

    public record Summary(UUID id, String username, String source, String state, String validUntil) {}

    @Transactional(readOnly = true)
    public List<Summary> search(Authentication actor, String username) {
        authorization.requireIdentity(actor);
        if (!authorization.hasRole(actor, "ADMIN")) throw new AccessDeniedException("Acesso reservado.");
        return plans.findCommercialPlans(username.strip()).stream()
                .map(r -> new Summary(r.getId(), r.getUsername(), r.getSource(), r.getState(), r.getValidUntil()))
                .toList();
    }
}
