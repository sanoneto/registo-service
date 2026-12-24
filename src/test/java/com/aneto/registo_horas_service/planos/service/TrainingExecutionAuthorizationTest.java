package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingExecutionAuthorizationTest {
    private final PlanoService plans = mock(PlanoService.class);
    private final PlanoDbStorage storage = mock(PlanoDbStorage.class);
    private final TrainingExecutionAuthorization authorization =
            new TrainingExecutionAuthorization(plans, storage, new ClinicalEligibilityService());
    private final PlanoResponseDTO plan = PlanoResponseDTO.builder()
            .link("fixture").nomeAluno("aluno").contaAssociada(true)
            .estadoPlano("ATIVO").estadoPedido("FINALIZADO").especialista("revisor").build();

    @Test
    void refusesToTrustUnverifiedAuthenticationObjectOrMissingContent() {
        var headerIdentity = new UsernamePasswordAuthenticationToken("aluno", null,
                AuthorityUtils.createAuthorityList("ROLE_USER"));
        assertThrows(AccessDeniedException.class, () -> authorization.requireExecution(plan, headerIdentity));
        verifyNoInteractions(storage);

        assertThrows(AccessDeniedException.class, () -> authorization.requireExecution(plan, verified("aluno")));
    }

    @Test
    void rejectsReviewFromDifferentSpecialistOrPolicyVersion() {
        for (var review : new TrainingPlanResponse.ClinicalReview[]{
                new TrainingPlanResponse.ClinicalReview("outro", Instant.EPOCH, ClinicalEligibilityService.POLICY_VERSION),
                new TrainingPlanResponse.ClinicalReview("revisor", Instant.EPOCH, "obsoleta")}) {
            var content = TrainingPlanResponse.builder().validationStatus("REVISTO_POR_PROFISSIONAL")
                    .clinicalReview(review).build();
            when(storage.loadForExecution("fixture")).thenReturn(Optional.of(content));
            assertThrows(AccessDeniedException.class, () -> authorization.requireExecution(plan, verified("aluno")));
            assertThrows(AccessDeniedException.class, () -> authorization.requirePublishable(plan));
        }
    }

    @Test
    void changeOfOwnerCannotBeBypassedThroughOldStorageKeyOrProfile() {
        plan.setNomeAluno("12345678-1111-2222-3333-012345678901");
        plan.setLink("planos/aluno/plan/legacy.json");
        var profile = com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder()
                .studentUsername("aluno").build();
        when(storage.load(plan.getLink())).thenReturn(Optional.of(TrainingPlanResponse.builder()
                .userProfile(profile).validationStatus("REVISTO_POR_PROFISSIONAL")
                .clinicalReview(new TrainingPlanResponse.ClinicalReview(
                        "revisor", Instant.EPOCH, ClinicalEligibilityService.POLICY_VERSION)).build()));
        assertThrows(AccessDeniedException.class, () -> authorization.requireExecution(plan, verified("aluno")));
    }

    @Test
    void aliasAndHistoricalPayloadDoNotProveOwnership() {
        var id = java.util.UUID.randomUUID();
        plan.setDataCreate("2026-01-02");
        when(plans.getByPlanoById(id)).thenReturn(plan);
        var actor = verified(java.util.UUID.randomUUID().toString());
        actor.setDetails(new VerifiedUsername("aluno"));
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanAccess(id.toString(), actor));
        assertFalse(authorization.ownsPlan(plan, actor.getName()));
        plan.setNomeAluno(actor.getName());
        plan.setClienteId(java.util.UUID.fromString(actor.getName()));
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanAccess(id.toString(), actor));
        plan.setDisponivel(true);
        assertSame(plan, authorization.requirePlanAccess(id.toString(), actor));
        verifyNoInteractions(storage);
    }

    @Test
    void historicalGrantDoesNotOverrideExclusiveAssignment() {
        var id = java.util.UUID.randomUUID();
        var account = java.util.UUID.randomUUID().toString();
        var actor = new UsernamePasswordAuthenticationToken(account, null,
                AuthorityUtils.createAuthorityList("ROLE_ESPECIALISTA"));
        actor.setDetails(new VerifiedUsername("revisor"));
        when(plans.getByPlanoById(id)).thenReturn(plan);
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanRead(id.toString(), actor));
        when(plans.legacyRead(id, true, account)).thenReturn(true, false);
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanRead(id.toString(), actor));
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanAccess(id.toString(), actor));
        assertThrows(AccessDeniedException.class, () -> authorization.requireOwner(plan, actor));
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanRead(id.toString(), verified(account)));
        assertThrows(AccessDeniedException.class, () -> authorization.requirePlanRead(id.toString(), actor));
    }

    private UsernamePasswordAuthenticationToken verified(String account) {
        var result = new UsernamePasswordAuthenticationToken(account, null,
                AuthorityUtils.createAuthorityList("ROLE_USER"));
        result.setDetails(new VerifiedUsername(account));
        return result;
    }
}
