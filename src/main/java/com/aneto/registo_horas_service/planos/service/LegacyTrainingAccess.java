package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
@RequiredArgsConstructor
public class LegacyTrainingAccess {
    private final TreinoRepository accounts;

    public record Scope(boolean administrator, String memberNumber) {}

    public Scope resolve(Authentication actor) {
        if (actor == null || !actor.isAuthenticated() || !(actor.getDetails() instanceof VerifiedUsername signed)) {
            throw denied();
        }
        var rows = accounts.activeMembership(actor.getName(), signed.value());
        if (rows.size() != 1) throw denied();
        var row = rows.getFirst();
        boolean admin = "ADMIN".equals(row.getAccountRole())
                && actor.getAuthorities().stream().anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority()));
        return new Scope(admin, row.getMemberNumber());
    }

    public void requireMember(Scope scope, String member) {
        if (!scope.administrator() && (member == null || member.isBlank() || !Objects.equals(scope.memberNumber(), member))) {
            throw denied();
        }
    }

    public void requireAdministrator(Authentication actor) {
        if (!resolve(actor).administrator()) throw denied();
    }

    private static AccessDeniedException denied() {
        return new AccessDeniedException("Recurso de treino indisponível.");
    }
}
