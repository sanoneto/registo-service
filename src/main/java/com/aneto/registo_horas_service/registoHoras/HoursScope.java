package com.aneto.registo_horas_service.registoHoras;

import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

public record HoursScope(String id, String username, boolean admin) {
    public static HoursScope current() {
        var actor = SecurityContextHolder.getContext().getAuthentication();
        if (actor == null || !actor.isAuthenticated() || !(actor.getDetails() instanceof VerifiedUsername signed))
            throw new AccessDeniedException("Sessao invalida");
        return new HoursScope(actor.getName(), signed.value(),
                actor.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
    }

    public String filter(String requested) {
        if (admin) return requested;
        if (id.equals(requested) || username.equals(requested) || "all".equals(requested)) return id;
        throw new AccessDeniedException("Sem acesso ao registo");
    }

    public boolean permits(String owner) {
        return admin || id.equals(owner);
    }
}
