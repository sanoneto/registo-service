package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OptRecommendationAccessTest {
    private final TrainingExecutionAuthorization authorization = mock(TrainingExecutionAuthorization.class);
    private final PlanoRepository plans = mock(PlanoRepository.class);
    private final Authentication actor = mock(Authentication.class);
    private final OptRecommendationController controller =
            new OptRecommendationController(Optional.empty(), authorization, null, plans);

    @Test void associationDirectoryIsRestrictedToResponsibleEligibleSpecialist() {
        var coach=UUID.randomUUID();
        var id=UUID.randomUUID();
        var plan=com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO.builder().build();
        when(authorization.loadPlan(id,false)).thenReturn(plan);
        when(authorization.requireIdentity(actor)).thenReturn(coach.toString());
        when(authorization.inaccessiblePlan()).thenReturn(new AccessDeniedException("denied"));
        assertThrows(AccessDeniedException.class,()->controller.associationClients(id,actor));
        when(authorization.isAssignedSpecialist(plan,actor)).thenReturn(true);
        assertThrows(AccessDeniedException.class,()->controller.associationClients(id,actor));
        verify(plans,never()).associationClients();
        when(plans.eligibleSpecialist(coach)).thenReturn(true);
        assertEquals("no-store",controller.associationClients(id,actor).getHeaders().getCacheControl());
        verify(plans).associationClients();
        verify(plans,never()).assignedPractitioners(anyString());
    }

    @Test void olderClientsDoNotGetTheWiderDirectory() {
        var subject=UUID.randomUUID().toString();
        when(authorization.requireIdentity(actor)).thenReturn(subject);
        controller.assignedAssociationClients(actor);
        verify(authorization).requireSpecialist(actor);
        verify(plans).assignedPractitioners(subject);
        verifyNoMoreInteractions(plans);
    }

    @Test void scopeIsAuthenticatedIdentityOnly() {
        String subject = UUID.randomUUID().toString();
        when(authorization.requireIdentity(actor)).thenReturn(subject);
        assertTrue(controller.practitioners(actor).isEmpty());
        verify(authorization).requireSpecialist(actor);
        verify(plans).assignedPractitioners(subject);
        verifyNoMoreInteractions(plans);
    }

    @Test void unauthorizedActorDoesNotReadDirectory() {
        doThrow(new AccessDeniedException("denied")).when(authorization).requireSpecialist(actor);
        assertThrows(AccessDeniedException.class, () -> controller.practitioners(actor));
        verifyNoInteractions(plans);
    }
}
