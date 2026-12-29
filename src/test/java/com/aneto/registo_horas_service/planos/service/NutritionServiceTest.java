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
        sut=new NutritionService(repo,auth,new ObjectMapper(),null);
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
    private com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest profile(){
        return com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder().age(35).weightKg(75d).heightCm(175d)
          .gender(com.aneto.registo_horas_service.planos.enums.Gender.MALE)
          .clinicalScreening(new com.aneto.registo_horas_service.planos.dto.ClinicalScreening(true,false,false,null)).build();
    }
    private NutritionEngine.Input inputs(String exclusion){
        return new NutritionEngine.Input(NutritionEngine.Activity.ACTIVE,List.of("08:00","12:00","16:00","20:00"),Set.of(),Set.of(173944),Set.of(exclusion),true);
    }
    @Test void computed(){
        var x=NutritionEngine.propose(profile(),inputs("leite"),sut.catalogue(),sut);
        assertEquals(2960,x.result().draft().rules().energy());
        assertEquals("Almoço",x.result().draft().meals().get(1).name());
        assertEquals("Lanche",x.result().draft().meals().get(2).name());
        assertTrue(x.result().draft().meals().stream().flatMap(m->m.portions().stream()).anyMatch(p->p.id()==173944));
        assertFalse(x.result().draft().rules().allowed().contains(170894));
        assertEquals(x,NutritionEngine.propose(profile(),inputs("leite"),sut.catalogue(),sut));
    }
    @Test void vegan(){
        var x=NutritionEngine.propose(profile(),inputs("vegan"),sut.catalogue(),sut);
        assertTrue(Collections.disjoint(x.result().draft().rules().allowed(),Set.of(171477,170894,175168,173424)));
    }
    @Test void adjusted(){
        var p=profile();p.setGender(com.aneto.registo_horas_service.planos.enums.Gender.FEMALE);
        p.setWeightKg(62d); p.setHeightCm(165d);
        var in=new NutritionEngine.Input(NutritionEngine.Activity.LOW,List.of("07:00","13:00","20:00"),Set.of(),Set.of(),Set.of("gluten"),true);
        var draft=NutritionEngine.propose(p,in,sut.catalogue(),sut).result().draft();
        assertTrue(Collections.disjoint(draft.rules().allowed(),Set.of(172688,168928,173904)));
        assertEquals(2172,draft.rules().energy());
        var changed=new ArrayList<>(draft.meals());
        changed.set(0,meal("07:00",172688,100));
        assertThrows(ResponseStatusException.class,()->sut.calculate(new Draft("a","b",changed,draft.rules()),false));
    }
    @Test void unknownAndClinical(){
        assertThrows(ResponseStatusException.class,()->NutritionEngine.propose(profile(),inputs("unknown"),sut.catalogue(),sut));
        var p=profile();p.setClinicalScreening(null);
        assertThrows(ResponseStatusException.class,()->NutritionEngine.propose(p,inputs("leite"),sut.catalogue(),sut));
    }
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
        when(auth.isOwner(plan,actor)).thenCallRealMethod();
        when(plan.isDisponivel()).thenReturn(true);
        when(plan.getClienteId()).thenReturn(actorId);
        assertEquals(1,sut.view(planId,actor).revisions().size());
        when(plan.isDisponivel()).thenReturn(false);
        assertTrue(sut.view(planId,actor).revisions().isEmpty());
        when(plan.isDisponivel()).thenReturn(true);
        when(plan.getClienteId()).thenReturn(UUID.randomUUID());
        when(actor.getName()).thenReturn("client");
        assertTrue(sut.view(planId,actor).revisions().isEmpty());
    }
}