package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.request.TrainingRoutine;
import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanLifecycleTest {
    private final LocalDate today=LocalDate.of(2026,1,1);
    private final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    private final Authentication actor=mock(Authentication.class);
    private final PlanLifecycleService service=new PlanLifecycleService(auth,mock(PlanoRepository.class));
    private final PlanoResponseDTO plan=PlanoResponseDTO.builder().estadoPlano("ATIVO").estadoPedido("PENDENTE").build();

    @Test void unapprovedHistoricalPlanRequiresReviewBeforeApproval() {
        plan.setEstadoPedido("FINALIZADO");
        plan.setContaAssociada(true);
        when(auth.isAssignedSpecialist(plan,actor)).thenReturn(true);
        when(auth.publicationReview(plan)).thenThrow(new org.springframework.security.access.AccessDeniedException("review"))
                .thenReturn(true);
        assertEquals("Rever plano",service.decide(plan,actor,today).next());
        assertEquals("Aprovar plano",service.decide(plan,actor,today).next());
    }

    @Test void renewalKeepsPlanPendingAndRequiresResponsibleSpecialist() {
        var repo=mock(PlanoRepository.class);
        var lifecycle=new PlanLifecycleService(auth,repo);
        var entity=new com.aneto.registo_horas_service.planos.modelos.Plano();
        var id=java.util.UUID.randomUUID();
        var end=PlanLifecycleService.today().plusDays(30);
        entity.setEstadoPedido(com.aneto.registo_horas_service.planos.enums.EstadoPedido.FECHADO);
        entity.setDataFim(PlanLifecycleService.today().minusDays(1));
        entity.setAprovadoEm(java.time.Instant.now());
        plan.setContaAssociada(true);
        plan.setClienteId(java.util.UUID.randomUUID());
        when(repo.findForUpdate(id)).thenReturn(java.util.Optional.of(entity));
        when(auth.loadPlan(id,false)).thenReturn(plan);
        when(auth.inaccessiblePlan()).thenReturn(new org.springframework.security.access.AccessDeniedException("negado"));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->lifecycle.defineTrainingEnd(id,end,actor));
        when(auth.isAssignedSpecialist(plan,actor)).thenReturn(true);
        lifecycle.defineTrainingEnd(id,end,actor);
        assertEquals(end,entity.getDataFim());
        assertNull(entity.getAprovadoEm());
        assertEquals("PENDENTE",entity.getEstadoPedido().name());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->lifecycle.defineTrainingEnd(id,end.plusDays(2),actor));
    }

    @Test void activationAndReviewAloneDoNotAllowExecution() {
        plan.setEstadoPedido("FINALIZADO");
        plan.setContaAssociada(true);
        plan.setClienteId(java.util.UUID.randomUUID());
        plan.setDataInicio(today.toString());
        when(auth.publicationReview(plan)).thenReturn(true);
        var pending = service.decide(plan,actor,today);
        assertFalse(pending.execute());
        assertEquals("Aguardar aprovação",pending.next());
        plan.setAprovadoEm(java.time.Instant.EPOCH);
        assertFalse(service.decide(plan,actor,today).execute());
        plan.setDisponivel(true);
        assertTrue(service.decide(plan,actor,today).execute());
        plan.setAcesso("EXPIRED");
        assertFalse(service.decide(plan,actor,today).execute());
    }

    @Test void linkDoesNotPublish() {
        when(auth.isAssignedSpecialist(plan,actor)).thenReturn(true);
        assertTrue(service.decide(plan,actor,today).associate());
        plan.setContaAssociada(true);
        assertFalse(service.decide(plan,actor,today).execute());
        assertFalse(service.decide(plan,actor,today).activate());
        when(auth.publicationReview(plan)).thenReturn(true);
        assertTrue(service.decide(plan,actor,today).activate());
        plan.setAcesso("EXPIRED");
        assertFalse(service.decide(plan,actor,today).activate());
    }
    @Test void userCannotActivateAndDatesAreInclusive() {
        plan.setContaAssociada(true);
        assertFalse(service.decide(plan,actor,today).activate());
        plan.setEstadoPedido("FINALIZADO");
        plan.setDataFim(today.toString());
        assertTrue(PlanLifecycleService.executable(plan,today));
        assertFalse(PlanLifecycleService.executable(plan,today.plusDays(1)));
        plan.setDataInicio(today.toString());
        assertFalse(PlanLifecycleService.executable(plan,today.minusDays(1)));
    }
    @Test void fullWeeksIncludeStartAndCrossCalendarBoundaries() {
        assertEquals(LocalDate.of(2028,3,1),PlanLifecycleService.trainingEnd(LocalDate.of(2028,2,24),1));
        assertEquals(LocalDate.of(2027,1,20),PlanLifecycleService.trainingEnd(LocalDate.of(2026,12,24),4));
        for (int weeks:new int[]{0,-1,Integer.MAX_VALUE})
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->PlanLifecycleService.trainingEnd(today,weeks));
    }

    @Test void occupationDoesNotDetermineRecovery() {
        for(String job:new String[]{"Administrativo","Operário",null}) {
            var routine=new TrainingRoutine(job,TrainingRoutine.Level.HIGH,8d,2d,6d,TrainingRoutine.Schedule.NIGHT,
                    null,6d,TrainingRoutine.Sleep.POOR,null,null);
            assertEquals(Recovery.NORMAL,routine.recovery(Recovery.NORMAL));
            assertEquals(Recovery.REDUCED,routine.recovery(Recovery.REDUCED));
            assertTrue(routine.guidance().contains("turnos"));
        }
        assertEquals(Recovery.REDUCED,new TrainingRoutine(null,null,null,null,null,null,null,null,null,null,true).recovery(Recovery.NORMAL));
        assertThrows(IllegalArgumentException.class,()->new TrainingRoutine(null,null,null,16d,10d,null,null,null,null,null,null));
    }
}
