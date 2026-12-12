package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class TrainingPlanAccessPolicy {
    private final PlanoService planoService;

    void requirePlanAccess(String planId, Authentication authentication) {
        if (planId == null || planId.isBlank()) return;
        PlanoResponseDTO plan = planoService.getByPlanoById(UUID.fromString(planId));
        if (plan == null) throw new java.util.NoSuchElementException("Plano não encontrado.");
        String alias = authentication.getDetails() instanceof VerifiedUsername username
                ? username.value() : authentication.getName();
        if (hasRole(authentication, "ADMIN")
                || authentication.getName().equals(plan.getEspecialista())
                || alias.equals(plan.getEspecialista())
                || (plan.isContaAssociada() && (ownsPlan(plan, authentication.getName()) || ownsPlan(plan, alias)))) {
            return;
        }
        throw new AccessDeniedException("O plano não pertence ao utilizador.");
    }

    boolean ownsPlan(PlanoResponseDTO plan, String username) {
        String link = plan.getLink();
        if (username.equals(plan.getNomeAluno())) return true;
        if (link == null) return false;
        int marker = link.lastIndexOf("/plan/");
        if (marker < 1) return false;
        return link.substring(link.lastIndexOf('/', marker - 1) + 1, marker).equals(username);
    }

    void requireSpecialist(Authentication authentication) {
        if (!hasRole(authentication, "ESPECIALISTA")) {
            throw new AccessDeniedException("A revisão requer um especialista.");
        }
    }

    boolean canManagePlans(Authentication authentication) {
        return hasRole(authentication, "ADMIN") || hasRole(authentication, "ESPECIALISTA");
    }

    boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }

}
