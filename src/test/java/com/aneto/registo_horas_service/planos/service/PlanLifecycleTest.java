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
