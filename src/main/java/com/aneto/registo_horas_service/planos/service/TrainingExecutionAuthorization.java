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

    @org.springframework.beans.factory.annotation.Autowired
    private PrescriptionCatalogueGuard prescriptionCatalogue;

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

    public static boolean privateDraft(PlanoResponseDTO plan) {
        return plan != null && !plan.isContaAssociada() && plan.getAlunoTempId() != null
                && plan.getAlunoTempId().startsWith("private:");
    }

    public void prepareRecipient(com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest profile,
                                 Authentication actor) {
        if (!profile.privateRecipient()) return;
        requireSpecialist(actor);
        if (profile.getStudentUsername() != null && !profile.getStudentUsername().isBlank())
            throw inaccessiblePlan();
        String name = java.util.Objects.toString(profile.getStudentName(), "").strip();
        if (name.length() > 80 || name.chars().anyMatch(Character::isISOControl)
                || (profile.getRecipientMode().name().equals("NEW_CLIENT") && name.isBlank()))
            throw new IllegalArgumentException("Indique uma referência válida para o cliente.");
        profile.setStudentName(name.isBlank() ? "Rascunho privado" : name);
        profile.setStudentUsername(null);
        profile.setAlunoTempId("private:" + UUID.randomUUID());
    }

    // Only GET handlers may use historical bindings. All mutations retain requirePlanAccess.
    public PlanoResponseDTO requirePlanRead(String planId, Authentication actor) {
        String principal = requireIdentity(actor);
        UUID id = UUID.fromString(planId);
        var plan = loadPlan(id, false);
        if (privateDraft(plan)) return requirePlanAccess(plan, actor);
        if (hasRole(actor, "ADMIN") || isAssignedSpecialist(plan, actor) || isOwner(plan, actor)
                || (hasRole(actor,"ESPECIALISTA") && plans.legacyRead(id,true,principal))) return plan;
        throw inaccessiblePlan();
    }

    public PlanoResponseDTO requirePlanAccess(String planId, Authentication actor) {
        requireIdentity(actor);
        if (planId == null || planId.isBlank()) return null;
        return requirePlanAccess(loadPlan(UUID.fromString(planId), false), actor);
    }

    public PlanoResponseDTO requirePlanAccess(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (privateDraft(plan) && !isAssignedSpecialist(plan, actor)) throw inaccessiblePlan();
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
        return plan.isDisponivel() && actor.getName().equals(String.valueOf(plan.getClienteId()));
    }

    public boolean isAssignedSpecialist(PlanoResponseDTO plan, Authentication actor) {
        return hasRole(actor, "ESPECIALISTA") && actor.getName().equals(plan.getEspecialista());
    }

    public void requireSpecialist(Authentication actor) {
        requireIdentity(actor);
        if (!hasRole(actor, "ESPECIALISTA")) throw new AccessDeniedException("A revisão requer um especialista.");
    }

    public boolean canManagePlans(Authentication actor) {
        return hasRole(actor, "ADMIN") || hasRole(actor, "ESPECIALISTA");
    }

    public boolean ownsPlan(PlanoResponseDTO plan, String target) {
        String owner = plan.getNomeAluno();
        if (!plan.isContaAssociada() || !stableId(owner) || target == null || target.isBlank()) return false;
        return owner.equals(target) || plans.resolveUserPublicIdByUsername(target).filter(owner::equals).isPresent();
    }

    public AccessDeniedException inaccessiblePlan() {
        return new AccessDeniedException("Plano indisponível.");
    }

    public TrainingPlanResponse requireExecution(PlanoResponseDTO plan, Authentication actor) {
        requireOwner(plan, actor);
        return requireExecutableContent(plan, requireCurrentContent(plan));
    }

    public TrainingPlanResponse requireObservedExecution(PlanoResponseDTO plan, Authentication actor) {
        requireIdentity(actor);
        if (!isAssignedSpecialist(plan, actor)) throw inaccessiblePlan();
        return requireExecutableContent(plan, requireCurrentContent(plan));
    }

    public TrainingPlanResponse requireExecutionSnapshot(PlanoResponseDTO plan, Authentication actor, boolean observed) {
        if (observed) {
            requireIdentity(actor);
            if (!isAssignedSpecialist(plan, actor)) throw inaccessiblePlan();
        } else {
            requireOwner(plan, actor);
        }
        var content = storage.load(plan.getLink())
                .orElseThrow(() -> new AccessDeniedException("O conteúdo atual do plano não está disponível para autorização."));
        return requireExecutableContent(plan, content);
    }

    public boolean eligibleSnapshot(PlanoResponseDTO plan, Authentication actor) {
        try {
            requireExecutionSnapshot(plan, actor, isAssignedSpecialist(plan,actor) && !isOwner(plan,actor));
            return true;
        } catch (AccessDeniedException | org.springframework.web.server.ResponseStatusException denied) {
            return false;
        }
    }

    private TrainingPlanResponse requireExecutableContent(PlanoResponseDTO plan, TrainingPlanResponse content) {
        if (plans.commercialAccessBlocked(plan.getId())) throw inaccessiblePlan();
        if (!plan.isDisponivel()) throw inaccessiblePlan();
        requireCurrentCatalogue(content);

        if (!PlanLifecycleService.executable(plan, PlanLifecycleService.today())) {
            throw new AccessDeniedException("O plano não está disponível para execução.");
        }

        if (clinicalEligibility.requiresReviewForExecution(content)) {
            requireValidReview(plan, content);
        }
        return content;
    }

    public void requirePublisher(PlanoResponseDTO plan, Authentication actor) {
        if (privateDraft(plan) && !isAssignedSpecialist(plan, actor)) throw inaccessiblePlan();
        requireIdentity(actor);
        if (!hasRole(actor, "ADMIN")
                && !isAssignedSpecialist(plan, actor)) {
            throw inaccessiblePlan();
        }
    }

    public void requirePublishable(PlanoResponseDTO plan) {
        publicationReview(plan);
    }

    boolean publicationReview(PlanoResponseDTO plan) {
        return publicationReview(plan,requireCurrentContent(plan));
    }

    java.util.Map<String,TrainingPlanResponse> snapshots(java.util.List<String> links) {
        return storage.snapshots(links);
    }

    boolean publicationReview(PlanoResponseDTO plan, TrainingPlanResponse content) {
        if (content==null) throw inaccessiblePlan();
        if (privateDraft(plan)) throw inaccessiblePlan();
        if (EstadoPedido.A_PROCESSAR.getDescricao().equals(plan.getEstadoPedido())
                || EstadoPedido.ERRO.getDescricao().equals(plan.getEstadoPedido())) {
            throw new AccessDeniedException("A geração do plano ainda não terminou com sucesso.");
        }
        requireCurrentCatalogue(content);
        if (clinicalEligibility.requiresReviewForExecution(content) || content.getClinicalReview()!=null)
            requireValidReview(plan, content);
        return content.getClinicalReview()!=null;
    }

    private void requireCurrentCatalogue(TrainingPlanResponse content) {
        if (content.getDeterministicPrescription() != null) {
            if (prescriptionCatalogue == null) throw inaccessiblePlan();
            prescriptionCatalogue.requireCurrent(content.getDeterministicPrescription());
        }
    }

    public boolean requiresClinicalReview(PlanoResponseDTO plan) {
        return clinicalEligibility.requiresReviewForExecution(requireCurrentContent(plan));
    }

    public boolean matchesActor(String identity, Authentication actor) {
        if (identity == null || identity.isBlank()) return false;
        if (identity.equals(actor.getName())) return true;
        if (actor.getDetails() instanceof VerifiedUsername username && identity.equals(username.value())) return true;
        return false;
    }

    public boolean hasRole(Authentication actor, String role) {
        return actor.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    private boolean stableId(String identity) {
        return identity != null && identity.matches("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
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
