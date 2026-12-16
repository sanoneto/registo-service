package com.aneto.registo_horas_service.planos.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.modelos.NutritionRevision;
import com.aneto.registo_horas_service.planos.repository.NutritionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import com.aneto.registo_horas_service.planos.service.NutritionService.*;

class NutritionServiceTest {
    final UUID planId=UUID.randomUUID(),actorId=UUID.randomUUID();
    final PlanoResponseDTO plan=mock(PlanoResponseDTO.class);
    final Authentication actor=mock(Authentication.class);
    final NutritionRepository repo=mock(NutritionRepository.class);
    final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    final List<NutritionRevision> rows=new ArrayList<>();
    NutritionService sut;

    @BeforeEach void setup() throws Exception {
        sut=new NutritionService(repo,auth,new ObjectMapper());
        when(actor.getName()).thenReturn(actorId.toString());
        when(auth.requireIdentity(actor)).thenReturn(actorId.toString());
        when(auth.loadPlan(planId,true)).thenReturn(plan);
        when(auth.requirePlanRead(planId.toString(),actor)).thenReturn(plan);
        when(auth.isAssignedSpecialist(plan,actor)).thenReturn(true);
        when(auth.inaccessiblePlan()).thenReturn(new org.springframework.security.access.AccessDeniedException("Denied"));
        when(plan.isContaAssociada()).thenReturn(true);
        when(plan.getNomeAluno()).thenReturn("client");
        when(repo.findByPlanIdOrderByVersionDesc(planId)).thenReturn(rows);
        when(repo.saveAndFlush(any())).thenAnswer(i->{var r=(NutritionRevision)i.getArgument(0);rows.addFirst(r);return r;});
    }
    Meal meal(String at,int id,int grams){return new Meal(at,"Meal","",List.of(new Portion(id,grams)));}
    Draft draft(Meal... ms){return new Draft("reviewed","checked",List.of(ms));}
    void save(){sut.apply(planId,actor,new Command(0,Action.DRAFT,draft(meal("09:00",173944,100)),false));}
    @Test void sum(){
        var v=sut.calculate(draft(meal("09:00",173944,100),meal("17:00",173944,200)),true);
        assertEquals(267,v.daily().kcal());assertEquals(3.3,v.daily().protein());
        assertEquals(68.5,v.daily().carbs());assertEquals(1,v.daily().fats());
    }
    @Test void invalid(){
        for(var bad:List.of(meal("25:10",173944,30),meal("09:00",1,100),meal("09:00",173944,-5)))
            assertThrows(ResponseStatusException.class,()->sut.calculate(draft(bad),true));
    }
    @Test void conflict(){save();assertEquals(409,assertThrows(ResponseStatusException.class,this::save).getStatusCode().value());}
    @Test void unqualified(){save();assertThrows(org.springframework.security.access.AccessDeniedException.class,()->sut.apply(planId,actor,new Command(1,Action.VALIDATED,null,true)));assertEquals(1,rows.size());}
    @Test void workflow(){
        save();
        when(repo.accredited(actorId)).thenReturn(true);
        assertThrows(ResponseStatusException.class,()->sut.apply(planId,actor,new Command(1,Action.PUBLISHED,null,true)));
        sut.apply(planId,actor,new Command(1,Action.VALIDATED,null,true));
        when(repo.accredited(actorId)).thenReturn(false);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->sut.apply(planId,actor,new Command(2,Action.PUBLISHED,null,true)));
        when(repo.accredited(actorId)).thenReturn(true);
        sut.apply(planId,actor,new Command(2,Action.PUBLISHED,null,true));
        assertEquals(3,rows.size());
        assertEquals(actorId,rows.getFirst().getAuthor());
        when(auth.isAssignedSpecialist(plan,actor)).thenReturn(false);
        when(actor.getName()).thenReturn("client");
        assertEquals(1,sut.view(planId,actor).revisions().size());
        when(actor.getName()).thenReturn("other");
        assertTrue(sut.view(planId,actor).revisions().isEmpty());
    }
}