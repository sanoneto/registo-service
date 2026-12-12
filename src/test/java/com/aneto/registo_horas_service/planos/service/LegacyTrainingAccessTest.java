package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.controller.PlanoPagamentoController;
import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository;
import static com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation.*;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacyTrainingAccessTest {
    @Test
    void activeDelegationForReadingDoesNotGrantAnyFinancialMutation() {
        var accounts = mock(TreinoRepository.class);
        var grants = mock(LegacyTrainingDelegationRepository.class);
        var access = new LegacyTrainingAccess(accounts, grants);
        var professional = UUID.randomUUID();
        var member = mock(TreinoRepository.Membership.class);
        when(member.getAccountRole()).thenReturn("PERSONAL_TRAINER");
        when(member.getPublicId()).thenReturn(professional);
        when(accounts.activeMembership(professional.toString(), "fixture")).thenReturn(List.of(member));
        var token = new UsernamePasswordAuthenticationToken(professional.toString(), null,
                AuthorityUtils.createAuthorityList("ROLE_PERSONAL_TRAINER"));
        token.setDetails(new VerifiedUsername("fixture"));
        var scope = access.resolve(token);
        when(grants.members(professional, "READ_PAYMENT")).thenReturn(List.of("100"));
        assertDoesNotThrow(() -> access.requireRead(scope, "100", READ_PAYMENT));
        assertThrows(AccessDeniedException.class, () -> access.requireRead(scope, "999", READ_PAYMENT));
        for (var operation : List.of(CREATE_PAYMENT, CREATE_RECORD, EDIT_RECORD, RESEND_RECEIPT)) {
            assertThrows(AccessDeniedException.class, () -> access.requireWrite(scope, "100", operation));
        }
        when(grants.lockPermission(professional, "CREATE_RECORD", "100")).thenReturn(List.of(1L), List.of());
        assertDoesNotThrow(() -> access.requireWrite(scope, "100", CREATE_RECORD));
        assertThrows(AccessDeniedException.class, () -> access.requireWrite(scope, "100", CREATE_RECORD));
        assertThrows(AccessDeniedException.class, () -> access.requireAdministrator(token));
    }

    @Test
    void checksCurrentMembershipAndRoleInsteadOfTrustingHeadersOrAnOldAdminRole() {
        var accounts = mock(TreinoRepository.class);
        var access = new LegacyTrainingAccess(accounts, mock(com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository.class));
        var token = new UsernamePasswordAuthenticationToken("test-principal", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
        assertThrows(AccessDeniedException.class, () -> access.resolve(token));
        token.setDetails(new VerifiedUsername("test-username"));
        assertThrows(AccessDeniedException.class, () -> access.resolve(token));
        var member = mock(TreinoRepository.Membership.class);
        when(member.getAccountRole()).thenReturn("USER");
        when(member.getMemberNumber()).thenReturn("synthetic-member");
        when(accounts.activeMembership("test-principal", "test-username")).thenReturn(List.of(member));
        assertThrows(AccessDeniedException.class, () -> access.requireAdministrator(token));

        var payments = mock(PlanoPagamentoService.class);
        var controller = new PlanoPagamentoController(payments, access);
        assertThrows(AccessDeniedException.class, () -> controller.getPlanoAtivoBySocio("another-member", token));
        verifyNoInteractions(payments);
        controller.getPlanoAtivoBySocio("synthetic-member", token);
        verify(payments).buscarPlanoAtivo("synthetic-member");
        when(member.getMemberNumber()).thenReturn(null);
        assertThrows(AccessDeniedException.class, () -> controller.getPlanoAtivoBySocio("synthetic-member", token));
    }
}
