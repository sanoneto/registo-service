package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TrainingExecutionAuthorization {
    private final PlanoService plans;
    private final PlanoDbStorage storage;
    private final ClinicalEligibilityService clinicalEligibility;

    public String requireIdentity(Authentication actor) {
        if (actor == null || !actor.isAuthenticated() || actor instanceof AnonymousAuthenticationToken
                || !(actor.getDetails() instanceof VerifiedUsername)
                || actor.getName() == null || actor.getName().isBlank()
                || !(hasRole(actor, "USER") || hasRole(actor, "ESTAGIARIO")
                || hasRole(actor, "ESPECIALISTA") || hasRole(actor, "ADMIN"))) {
            throw new AccessDeniedException("Identidade do praticante inválida.");
        }
        return actor.getName();
    }

    public PlanoResponseDTO requirePlanAccess(String planId, Authentication actor) {
        requireIdentity(actor);
        if (planId == null || planId.isBlank()) return null;
        return requirePlanAccess(loadPlan(UUID.fromString(planId), false), actor);
    }

    public PlanoResponseDTO requirePlanAccess(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!hasRole(actor, "ADMIN") && !isAssignedSpecialist(plan, actor) && !isOwner(plan, actor)) {
            throw inaccessiblePlan();
        }
        return plan;
    }

    public PlanoResponseDTO loadPlan(UUID id, boolean lock) {
        try {
            var plan = lock ? plans.lockPlanForUpdate(id) : plans.getByPlanoById(id);
            if (plan != null) return plan;
        } catch (NoSuchElementException | jakarta.persistence.EntityNotFoundException ignored) {
            // Missing and inaccessible plans share the same response.
        }
        throw inaccessiblePlan();
    }

    public void requireOwner(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!isOwner(plan, actor)) throw inaccessiblePlan();
    }

    private boolean isOwner(PlanoResponseDTO plan, Authentication actor) {
        if (!plan.isContaAssociada()) return false;
        if (matchesActor(plan.getNomeAluno(), actor)) return true;
        String link = plan.getLink();
        return link != null && storage.load(link)
                .filter(content -> ownsPlan(plan, content, actor)).isPresent();
    }

    public boolean isAssignedSpecialist(PlanoResponseDTO plan, Authentication actor) {
        return hasRole(actor, "ESPECIALISTA") && matchesActor(plan.getEspecialista(), actor);
    }

    public void requireSpecialist(Authentication actor) {
        requireIdentity(actor);
        if (!hasRole(actor, "ESPECIALISTA")) throw new AccessDeniedException("A revisão requer um especialista.");
    }

    public boolean canManagePlans(Authentication actor) {
        return hasRole(actor, "ADMIN") || hasRole(actor, "ESPECIALISTA");
    }

    public String verifiedUsername(Authentication actor) {
        requireIdentity(actor);
        return ((VerifiedUsername) actor.getDetails()).value();
    }

    public boolean ownsPlan(PlanoResponseDTO plan, String target) {
        String owner = plan.getNomeAluno();
        return plan.isContaAssociada() && (target.equals(owner) || (owner != null
                && plans.resolveUserPublicIdByUsername(owner).filter(target::equals).isPresent())
                || plans.resolveUserPublicIdByUsername(target).filter(id -> id.equals(owner)).isPresent());
    }

    public AccessDeniedException inaccessiblePlan() {
        return new AccessDeniedException("Plano indisponível.");
    }

    public TrainingPlanResponse requireExecution(PlanoResponseDTO plan, Authentication actor) {
        requireOwner(plan, actor);
        return requireExecutableContent(plan);
    }

    public TrainingPlanResponse requireObservedExecution(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!isAssignedSpecialist(plan, actor)) throw inaccessiblePlan();
        return requireExecutableContent(plan);
    }

    private TrainingPlanResponse requireExecutableContent(PlanoResponseDTO plan) {
        TrainingPlanResponse content = requireCurrentContent(plan);

        String status = plan.getEstadoPedido();
        if (!EstadoPlano.ATIVO.name().equals(plan.getEstadoPlano())
                || !(EstadoPedido.PENDENTE.getDescricao().equals(status)
                || EstadoPedido.FINALIZADO.getDescricao().equals(status))) {
            throw new AccessDeniedException("O plano não está disponível para execução.");
        }

        if (clinicalEligibility.requiresReviewForExecution(content)) {
            requireValidReview(plan, content);
            if (!EstadoPedido.FINALIZADO.getDescricao().equals(status)) {
                throw new AccessDeniedException("O plano clínico ainda não foi publicado.");
            }
        }
        return content;
    }

    public void requirePublisher(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!hasRole(actor, "ADMIN")
                && !isAssignedSpecialist(plan, actor)) {
            throw inaccessiblePlan();
        }
    }

    public void requirePublishable(PlanoResponseDTO plan) {
        if (EstadoPedido.A_PROCESSAR.getDescricao().equals(plan.getEstadoPedido())
                || EstadoPedido.ERRO.getDescricao().equals(plan.getEstadoPedido())) {
            throw new AccessDeniedException("A geração do plano ainda não terminou com sucesso.");
        }
        TrainingPlanResponse content = requireCurrentContent(plan);
        if (clinicalEligibility.requiresReviewForExecution(content)) requireValidReview(plan, content);
    }

    public boolean requiresClinicalReview(PlanoResponseDTO plan) {
        return clinicalEligibility.requiresReviewForExecution(requireCurrentContent(plan));
    }

    public boolean matchesActor(String identity, Authentication actor) {
        if (identity == null || identity.isBlank()) return false;
        if (identity.equals(actor.getName())) return true;
        if (actor.getDetails() instanceof VerifiedUsername username && identity.equals(username.value())) return true;
        return plans.resolveUserPublicIdByUsername(identity).filter(actor.getName()::equals).isPresent();
    }

    public boolean hasRole(Authentication actor, String role) {
        return actor.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    private boolean ownsPlan(PlanoResponseDTO plan, TrainingPlanResponse content, Authentication actor) {
        String owner = plan.getNomeAluno();
        if (matchesActor(owner, actor)) return true;

        // An account recorded as the owner takes precedence over stale JSON or a legacy storage path.
        if (owner != null && (owner.matches("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
                || plans.resolveUserPublicIdByUsername(owner).isPresent())) return false;

        // Older plans can use a display name in the relational record.
        var profile = content.getUserProfile();
        return profile != null && owner != null && owner.equals(profile.getStudentName())
                && matchesActor(profile.getStudentUsername(), actor);
    }

    private TrainingPlanResponse requireCurrentContent(PlanoResponseDTO plan) {
        // A stale S3 backup cannot authorise writes when the database copy is unavailable.
        return storage.loadForExecution(plan.getLink())
                .orElseThrow(() -> new AccessDeniedException("O conteúdo atual do plano não está disponível para autorização."));
    }

    private void requireValidReview(PlanoResponseDTO plan, TrainingPlanResponse content) {
        var review = content.getClinicalReview();
        if (review == null || !"REVISTO_POR_PROFISSIONAL".equals(content.getValidationStatus())
                || review.reviewedAt() == null || review.reviewedAt().isAfter(Instant.now())
                || !ClinicalEligibilityService.POLICY_VERSION.equals(review.policyVersion())
                || review.reviewer() == null || review.reviewer().isBlank()
                || !review.reviewer().equals(plan.getEspecialista())) {
            throw new AccessDeniedException("O plano clínico requer revisão profissional válida.");
        }
    }
}
