package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.response.*;
import com.aneto.registo_horas_service.planos.service.*;
import java.util.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CoachHistory36HttpTest {
    @Test void scopeAndDraftRequirePermissionAndResponseContainsOnlyAggregates() throws Exception {
        var actorId=UUID.randomUUID();
        var planId=UUID.randomUUID();
        var actor=new UsernamePasswordAuthenticationToken(actorId.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("synthetic-client"));
        var identity=mock(TrainingBearerIdentity.class);
        when(identity.authenticate("Bearer synthetic")).thenReturn(actor);
        var access=mock(TrainingExecutionAuthorization.class);
        when(access.requireIdentity(actor)).thenReturn(actor.getName());
        var history=mock(TrainingHistoryService.class);
        when(history.planVersion(planId,actor)).thenReturn("published");
        var diary=mock(CoachDiaryReader.class);
        var privacy=mock(CoachPrivacy.class);
        when(privacy.permit(CoachSimulation.digest("COACH_SIM/"+actorId))).thenReturn("12");
        var now=Instant.parse("2026-06-08T10:00:00Z");
        var plan=PlanoResponseDTO.builder().clienteId(actorId).aprovadoPor(UUID.randomUUID())
            .aprovadoEm(now.minusSeconds(6000000)).disponivel(true).contaAssociada(true).build();
        var training=new TrainingPlanResponse();
        training.setPlan(List.of(new TrainingDay("segunda-feira",List.of(mock(TrainingExercise.class)))));
        when(access.requirePlanRead(planId.toString(),actor)).thenReturn(plan);
        when(access.requireExecutionSnapshot(plan,actor,false)).thenReturn(training);
        var api=new CoachHistoryController(identity,access,history,diary,privacy,now.plusSeconds(60),Clock.fixed(now,ZoneOffset.UTC));
        var mvc=MockMvcBuilders.standaloneSetup(api).build();
        var url="/api/v1/training/coach/history/"+planId;
        String scope="X-Coach-History-Scope";
        mvc.perform(get(url).principal(actor).header("Authorization","Bearer synthetic")).andExpect(status().isBadRequest());
        mvc.perform(get(url).principal(actor).header("Authorization","Bearer synthetic").header(scope,"TRAINING")
            .param("draft","NUTRITIONIST")).andExpect(status().isForbidden());
        verifyNoInteractions(diary);
        var response=mvc.perform(get(url).principal(actor).header("Authorization","Bearer synthetic").header(scope,"TRAINING"))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.comparisons.length()").value(3))
            .andExpect(jsonPath("$.comparisons[0].current.scheduled").value(1))
            .andExpect(jsonPath("$.draft").doesNotExist()).andReturn().getResponse().getContentAsString();
        assertFalse(response.contains(actorId.toString()) || response.contains("synthetic-client") || response.contains(planId.toString()));
        when(diary.read(eq(actor),eq(planId),any(),any())).thenThrow(new ResponseStatusException(FORBIDDEN));
        mvc.perform(get(url).principal(actor).header("Authorization","Bearer synthetic").header(scope,"TRAINING_AND_DIARY"))
            .andExpect(status().isForbidden());
        plan.setAprovadoPor(null);
        mvc.perform(get(url).principal(actor).header("Authorization","Bearer synthetic").header(scope,"TRAINING"))
            .andExpect(status().isForbidden());
    }
}
