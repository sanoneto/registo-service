package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.controller.CommercialPlanController;
import com.aneto.registo_horas_service.planos.repository.CommercialPlanRepository;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CommercialPlanLookupTest {
    private final CommercialPlanRepository plans = mock(CommercialPlanRepository.class);
    private final CommercialPlanLookup lookup = new CommercialPlanLookup(
            mock(TrainingExecutionAuthorization.class, CALLS_REAL_METHODS), plans);

    private UsernamePasswordAuthenticationToken actor(String role) {
        var user = new UsernamePasswordAuthenticationToken(UUID.randomUUID().toString(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        user.setDetails(new VerifiedUsername("synthetic"));
        return user;
    }

    @Test void rejectsUnverifiedAndNonAdministratorsBeforeQuery() {
        for (String role : List.of("USER","ESTAGIARIO","ESPECIALISTA"))
            assertThrows(AccessDeniedException.class, () -> lookup.search(actor(role), "qa"));
        var admin = actor("ADMIN");
        admin.setDetails(null);
        assertThrows(AccessDeniedException.class, () -> lookup.search(admin, "qa"));
        verifyNoInteractions(plans);
    }

    @Test void adminReceivesOnlyCommercialFields() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new CommercialPlanController(lookup)).build();
        var row = mock(CommercialPlanRepository.Row.class);
        var id = UUID.randomUUID();
        when(row.getId()).thenReturn(id);
        when(row.getUsername()).thenReturn("qa");
        when(row.getState()).thenReturn("UNLINKED");
        when(plans.findCommercialPlans("qa")).thenReturn(List.of(row));
        var path = "/api/v1/planos/comercial/pesquisa";
        mvc.perform(post(path).principal(actor("ADMIN")).contentType("application/json")
                .content("{\"username\":\" \"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(plans);
        mvc.perform(post(path).principal(actor("ADMIN")).contentType("application/json")
                .content("{\"username\":\" qa \"}")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control","no-store"))
                .andExpect(content().json("""
                    [{"id":"%s","username":"qa","source":null,"state":"UNLINKED","validUntil":null}]
                    """.formatted(id), true));
    }
}
