package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.controller.PlanoPagamentoController;
import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacyTrainingAccessTest {
    @Test
    void checksCurrentMembershipAndRoleInsteadOfTrustingHeadersOrAnOldAdminRole() {
        var accounts = mock(TreinoRepository.class);
        var access = new LegacyTrainingAccess(accounts);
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
