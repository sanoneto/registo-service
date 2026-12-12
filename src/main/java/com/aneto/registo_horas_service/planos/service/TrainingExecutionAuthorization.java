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

    public TrainingPlanResponse requireExecution(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!plan.isContaAssociada()) throw new AccessDeniedException("O plano não tem uma conta associada.");

        TrainingPlanResponse content = requireCurrentContent(plan);
        if (!ownsPlan(plan, content, actor)) throw new AccessDeniedException("O plano não pertence ao praticante.");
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
                && !(hasRole(actor, "ESPECIALISTA") && matchesActor(plan.getEspecialista(), actor))) {
            throw new AccessDeniedException("Só o especialista responsável ou um administrador pode gerir a publicação.");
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
