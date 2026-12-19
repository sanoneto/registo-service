package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository;
import com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class LegacyTrainingAccess {
    private final TreinoRepository accounts;

    private final LegacyTrainingDelegationRepository delegations;
    private static final Set<String> PROFESSIONAL_ROLES = Set.of("PERSONAL_TRAINER", "GINASIO", "ESPECIALISTA");

    public record Scope(boolean administrator, String memberNumber, UUID professionalId) {}

    public Scope resolve(Authentication actor) {
        if (actor == null || !actor.isAuthenticated() || !(actor.getDetails() instanceof VerifiedUsername signed)) {
            throw denied();
        }
        var rows = accounts.activeMembership(actor.getName(), signed.value());
        if (rows.size() != 1) throw denied();
        var row = rows.getFirst();
        boolean admin = "ADMIN".equals(row.getAccountRole())
                && actor.getAuthorities().stream().anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority()));
        String role = row.getAccountRole();
        boolean professional = role != null && PROFESSIONAL_ROLES.contains(role)
                && actor.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
        return new Scope(admin, row.getMemberNumber(), professional ? row.getPublicId() : null);
    }

    public void requireAdministrator(Authentication actor) {
        if (!resolve(actor).administrator()) throw denied();
    }

    public UUID requireAdministrationIdentity(Authentication actor) {
        requireAdministrator(actor);
        var signed = (VerifiedUsername) actor.getDetails();
        return accounts.activeMembership(actor.getName(), signed.value()).stream().findFirst()
                .map(TreinoRepository.Membership::getPublicId).orElseThrow(LegacyTrainingAccess::denied);
    }

    public List<String> delegatedMembers(Scope scope, Operation operation) {
        return scope.professionalId() == null ? List.of() : delegations.members(scope.professionalId(), operation.name());
    }

    public void requireRead(Scope scope, String member, Operation operation) {
        if (!scope.administrator() && (member == null || member.isBlank()
                || (!Objects.equals(scope.memberNumber(), member) && !delegatedMembers(scope, operation).contains(member)))) {
            throw denied();
        }
    }

    public void requireWrite(Scope scope, String member, Operation operation) {
        if (!canWrite(scope, member, operation)) throw denied();
    }

    public boolean canWrite(Scope scope, String member, Operation operation) {
        return scope.administrator() || (scope.professionalId() != null && member != null && !member.isBlank()
                && !delegations.lockPermission(scope.professionalId(), operation.name(), member).isEmpty());
    }

    public static AccessDeniedException denied() {
        return new AccessDeniedException("Recurso de treino indisponível.");
    }
}
