package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanoApprovalControllerTest {
    private final UUID coach=UUID.randomUUID(),client=UUID.randomUUID(),id=UUID.randomUUID();
    private final PlanoRepository repo=mock(PlanoRepository.class);
    private final PlanoService service=mock(PlanoService.class);
    private final PlanoDbStorage storage=mock(PlanoDbStorage.class);
    private final TrainingPlanService training=mock(TrainingPlanService.class);
    private final PlanoApprovalController api=new PlanoApprovalController(repo,
            new TrainingExecutionAuthorization(service,storage,new ClinicalEligibilityService()),training);
    private final Plano plan=new Plano();
    private final PlanoResponseDTO dto=PlanoResponseDTO.builder().id(id.toString()).clienteId(client)
            .especialista(coach.toString()).contaAssociada(true).estadoPedido("FINALIZADO").link("fixture").build();

    PlanoApprovalControllerTest(){
        when(service.lockPlanForUpdate(id)).thenReturn(dto);
        when(repo.clientName(client)).thenReturn(Optional.of("cliente"));
        when(repo.findForUpdate(id)).thenReturn(Optional.of(plan));
    }

    private UsernamePasswordAuthenticationToken actor(UUID subject,String role){
        var auth=new UsernamePasswordAuthenticationToken(subject.toString(),null,AuthorityUtils.createAuthorityList(role));
        auth.setDetails(new VerifiedUsername("fixture"));
        return auth;
    }

    @Test void associationRequiresOwnerEligibleAccountAndConfirmationButNotPriorAssignment() {
        var specialist=actor(coach,"ROLE_ESPECIALISTA");
        var target=UUID.randomUUID();
        when(repo.eligibleSpecialist(coach)).thenReturn(true);
        assertThrows(ResponseStatusException.class,()->api.associate(id,target,true,specialist));
        when(repo.clientName(target)).thenReturn(Optional.of("eligible"));
        assertThrows(ResponseStatusException.class,()->api.associate(id,target,false,specialist));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->api.associate(id,target,true,actor(UUID.randomUUID(),"ROLE_ESPECIALISTA")));
        verifyNoInteractions(training);
        api.associate(id,target,true,specialist);
        verify(training).associateConfirmed(id,target);
        assertEquals(target,plan.getClienteId());
        assertNull(plan.getAprovadoEm());
        verify(repo,never()).assignedPractitioners(anyString());
    }

    @Test void refusesUnassignedSpecialistAdminClientAndStaleRecipient(){
        for(var auth:java.util.List.of(actor(UUID.randomUUID(),"ROLE_ESPECIALISTA"),
                actor(coach,"ROLE_ADMIN"),actor(client,"ROLE_USER")))
            assertThrows(AccessDeniedException.class,()->api.approve(id,client,auth));
        assertThrows(ResponseStatusException.class,()->api.approve(id,UUID.randomUUID(),actor(coach,"ROLE_ESPECIALISTA")));
        verifyNoInteractions(storage);
        assertNull(plan.getAprovadoEm());
    }

    @Test void clinicalReviewAndPublicationAreSeparateFromExplicitApproval(){
        var auth=actor(coach,"ROLE_ESPECIALISTA");
        var content=TrainingPlanResponse.builder().reviewRequiredForEdits(true).build();
        when(storage.loadForExecution("fixture")).thenReturn(Optional.of(content));
        assertThrows(AccessDeniedException.class,()->api.approve(id,client,auth));
        content.setClinicalReview(new TrainingPlanResponse.ClinicalReview(coach.toString(),Instant.EPOCH,
                ClinicalEligibilityService.POLICY_VERSION));
        content.setValidationStatus("REVISTO_POR_PROFISSIONAL");
        dto.setEstadoPedido("PENDENTE");
        assertThrows(ResponseStatusException.class,()->api.approve(id,client,auth));
        dto.setEstadoPedido("FINALIZADO");
        assertNull(plan.getAprovadoEm());
        api.approve(id,client,auth);
        var first=plan.getAprovadoEm();
        assertNotNull(first);
        assertEquals(coach,plan.getAprovadoPor());
        api.approve(id,client,auth);
        assertEquals(first,plan.getAprovadoEm());
    }
}
