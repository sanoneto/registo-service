package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.dto.*;
import com.aneto.registo_horas_service.planos.dto.response.*;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.aneto.registo_horas_service.planos.service.NutritionService;
import java.time.Instant;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachDevControllerTest {
    final TrainingBearerIdentity identity=mock(TrainingBearerIdentity.class);
    final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    final WorkoutSessionRepository sessions=mock(WorkoutSessionRepository.class);
    final NutritionService nutrition=mock(NutritionService.class);
    final DataSource db=mock(DataSource.class);
    final UUID planId=UUID.randomUUID();
    final PlanoResponseDTO plan=mock(PlanoResponseDTO.class);
    final TrainingPlanResponse content=mock(TrainingPlanResponse.class);
    final TrainingDay day=mock(TrainingDay.class);
    final String account=UUID.randomUUID().toString();
    final UsernamePasswordAuthenticationToken actor=new UsernamePasswordAuthenticationToken(account,null,
        List.of(new SimpleGrantedAuthority("ROLE_USER")));
    final PlatformTransactionManager transactions=mock(PlatformTransactionManager.class);
    final CoachDevController api=new CoachDevController(identity,auth,sessions,nutrition,db,transactions,Instant.EPOCH.toString(),0);

    @BeforeEach void setup() {
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(plan.getNomeAluno()).thenReturn(account);
        when(identity.authenticate("dev")).thenReturn(actor);
        when(auth.requireIdentity(actor)).thenReturn(account);
        when(auth.requirePlanRead(planId.toString(),actor)).thenReturn(plan);
        when(plan.getAprovadoEm()).thenReturn(Instant.EPOCH);
        when(plan.getAprovadoPor()).thenReturn(UUID.randomUUID());
        when(auth.requireExecution(plan,actor)).thenReturn(content);
        when(nutrition.view(planId,actor)).thenReturn(view());
        when(content.getPlan()).thenReturn(List.of(day));
        when(day.getDay()).thenReturn("Dia 1");
    }
    String body(String intent) {
        return "{\"planId\":\""+planId+"\",\"intent\":\""+intent+"\",\"dayIndex\":0}";
    }
    CoachSimulation.Result ask(String intent) {
        return api.query("dev",UUID.randomUUID(),body(intent).getBytes(UTF_8)).getBody();
    }
    @Test void opensSeparateTransactionsForBothAuthorisationChecks() {
        ask("TODAY");
        verify(transactions,times(2)).getTransaction(argThat(tx -> tx.getPropagationBehavior()==TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(transactions,times(2)).commit(any());
    }
    @Test void rejectsLegacyReadOnlyPlan() {
        when(plan.getNomeAluno()).thenReturn("historic");
        assertEquals(403,assertThrows(ResponseStatusException.class,()->ask("MEALS")).getStatusCode().value());
        verifyNoInteractions(nutrition,db,sessions);
    }
    @Test void refusesUnapprovedAndSelfApproved() {
        when(plan.getAprovadoPor()).thenReturn(null,UUID.fromString(account));
        for(int i=0;i<2;i++) assertEquals(403,assertThrows(ResponseStatusException.class,()->ask("MEALS")).getStatusCode().value());
        verifyNoInteractions(db,sessions);
    }
    @Test void rejectsUntrustedContextAndDuplicates() {
        var original=body("MEALS");
        for (String invalid:List.of(original.replace("{","{\"prompt\":\"x\","),
            original.replace("{","{\"dayIndex\":1,"),body("CHANGE"),original+"{}",
            original.replace(":0}",":-1}"))) {
            assertEquals(400,assertThrows(ResponseStatusException.class,
                ()->api.query("dev",UUID.randomUUID(),invalid.getBytes(UTF_8))).getStatusCode().value());
        }
        verifyNoInteractions(identity,db,sessions);
    }
    @Test void rejectsRevokedSessionOnReturn() {
        when(identity.authenticate("dev")).thenReturn(actor).thenReturn(null);
        assertEquals(401,assertThrows(ResponseStatusException.class,()->ask("TODAY")).getStatusCode().value());
    }
    @Test void readsOnlyApprovedContent() {
        var diet=mock(DietPlan.class);
        var meal=mock(Meal.class);
        when(content.getDietPlan()).thenReturn(diet);
        when(diet.getMeals()).thenReturn(List.of(meal));
        when(meal.getTime()).thenReturn("13:00");
        when(meal.getDescription()).thenReturn("Sopa");
        var exercise=mock(TrainingExercise.class);
        when(day.getExercises()).thenReturn(List.of(exercise));
        when(exercise.getName()).thenReturn("Remada");
        when(exercise.getSets()).thenReturn("2");
        when(exercise.getReps()).thenReturn("8");
        assertEquals(List.of("13:00 — Sopa"),ask("MEALS").facts());
        assertEquals(List.of("Remada (2 × 8)"),ask("EXERCISES").facts());
        assertTrue(ask("TODAY").facts().isEmpty());
        assertTrue(ask("PENDING").facts().isEmpty());
        when(sessions.find(account,planId,"Dia 1")).thenReturn(Optional.of(
            new Snapshot(1,"{\"active\":{\"entries\":[{}, {\"result\":{\"status\":\"skipped\"}}]}}")));
        assertEquals(List.of("Séries sem registo na sessão guardada — 1"),ask("PENDING").facts());
        verifyNoInteractions(db);
    }

    private NutritionService.View view(NutritionService.Revision... revisions) {
        return new NutritionService.View(false,false,List.of(),List.of(revisions),Map.of());
    }
    private NutritionService.Revision revision(int version,String status,String label) {
        var meal=new NutritionService.Meal("13:00",label,"Sopa",List.of());
        var draft=new NutritionService.Draft("","",List.of(meal));
        return new NutritionService.Revision(version,status,Instant.EPOCH,
            new NutritionService.Result(draft,List.of(),null,"fixture"));
    }
    @Test void coachUsesLatestPublishedNutritionOnly() {
        when(nutrition.view(planId,actor)).thenReturn(view(revision(4,"DRAFT","Privado"),
            revision(3,"VALIDATED","Pendente"),revision(2,"PUBLISHED","Almoço"),revision(1,"PUBLISHED","Antigo")));
        assertEquals(List.of("13:00 — Almoço · Sopa"),ask("MEALS").facts());
        verifyNoInteractions(db,sessions);
    }
    @Test void coachStopsIfNutritionChangesDuringRequest() {
        when(nutrition.view(planId,actor)).thenReturn(view(revision(1,"PUBLISHED","Almoço")))
            .thenReturn(view(revision(2,"PUBLISHED","Almoço")));
        assertEquals(409,assertThrows(ResponseStatusException.class,()->ask("MEALS")).getStatusCode().value());
    }
    @Test void coachRejectsNutritionEditorProjection() {
        when(nutrition.view(planId,actor)).thenReturn(new NutritionService.View(true,true,List.of(),List.of(),Map.of()));
        assertEquals(403,assertThrows(ResponseStatusException.class,()->ask("MEALS")).getStatusCode().value());
        verifyNoInteractions(db,sessions);
    }
}
