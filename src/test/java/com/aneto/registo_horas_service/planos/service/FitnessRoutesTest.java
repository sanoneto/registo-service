package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.HybridReview;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FitnessRoutesTest {
    private final FitnessRoutes routes = new FitnessRoutes("P7,P8",null,null);

    private Context context(Level level) {
        var c=mock(Context.class,RETURNS_DEEP_STUBS);
        when(c.experience()).thenReturn(level);
        when(c.protocolId()).thenReturn("nasm_hipertrofia");
        when(c.readiness().goal()).thenReturn(Goal.HYPERTROPHY);
        when(c.recovery()).thenReturn(Recovery.NORMAL);
        when(c.preferredFrequency()).thenReturn(3);
        when(c.highEffortIds()).thenReturn(Set.of());
        return c;
    }

    @Test void exactWeeksAndSecondsRequired() {
        assertEquals(19,routes.ids().size());
        for(var level:List.of(Level.MODERATE,Level.HIGH)) {
            var a=routes.select(context(level),RecoveryPolicy.State.READY);
            var result=mock(Result.class);
            var review=mock(HybridReview.class);
            when(result.plan()).thenReturn(a.plan());
            when(result.sessionSeconds()).thenReturn(a.seconds());
            when(review.weeks()).thenReturn(a.weeks());
            a.verify(result,review);
            assertEquals(level==Level.MODERATE ? List.of(510,456,510,456):List.of(536,480,536,480),
                a.weeks().stream().map(w->w.dynamicReps()).toList());
            when(review.weeks()).thenReturn(Collections.nCopies(4,a.weeks().getFirst()));
            assertThrows(ResponseStatusException.class,()->a.verify(result,review));
            when(review.weeks()).thenReturn(a.weeks());
            when(result.sessionSeconds()).thenReturn(Map.of());
            assertThrows(ResponseStatusException.class,()->a.verify(result,review));
        }
    }

    @Test void refuseOtherRoutesAndUnrecovered() {
        assertThrows(IllegalArgumentException.class,()->new FitnessRoutes("P7,P1",null,null));
        var one=new FitnessRoutes("P7",null,null);
        var c=context(Level.HIGH);
        assertThrows(ResponseStatusException.class,()->one.select(c,RecoveryPolicy.State.READY));
        for(var state:RecoveryPolicy.State.values()) if(state!=RecoveryPolicy.State.READY)
            assertThrows(ResponseStatusException.class,()->routes.select(c,state));
    }

    @Test void releasePerimeter() {
        var env=new MockEnvironment().withProperty("training.prescription.commercial","true")
            .withProperty("training.prescription.persistence","true")
            .withProperty("training.prescription.v1-only","true")
            .withProperty("training.catalog.dynamic","true");
        env.setActiveProfiles("prod");
        FitnessRoutesConfiguration.verify(env,routes);
        for(String flag:List.of("prescription.hybrid-dev","ai-personalization.provider-enabled")) {
            env.setProperty("training."+flag,"true");
            assertThrows(IllegalStateException.class,()->FitnessRoutesConfiguration.verify(env,routes));
            env.setProperty("training."+flag,"false");
        }
        env.setProperty("training.prescription.catalog-ids","142");
        assertThrows(IllegalStateException.class,()->FitnessRoutesConfiguration.verify(env,routes));
    }

    @Test void scopeNeverLeaksIntoV1() throws Exception {
        var p=com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder().fitnessRoute("P7").build();
        assertNull(FitnessScope.policy(null));
        assertThrows(ResponseStatusException.class,()->new FitnessScope(null,p));
        try(var scope=new FitnessScope(routes,p)){
            assertNotNull(FitnessScope.policy(null));
            assertFalse(java.util.concurrent.CompletableFuture.supplyAsync(FitnessScope::active).get());
            assertThrows(ResponseStatusException.class,()->routes.select(context(Level.HIGH),RecoveryPolicy.State.READY));
            try(var nested=new FitnessScope(routes,null)){assertFalse(FitnessScope.active());}
            assertEquals("P7",FitnessScope.current().id());
        }
        assertFalse(FitnessScope.active());
    }
    @Test void reviewOnlyUsesActualDaysAndKeepsCommercialBoundaries() {
        var c=context(Level.HIGH);
        var r=mock(Result.class);
        var plan=mock(Plan.class);
        when(r.plan()).thenReturn(plan);
        var block=routes.require("P8").plan().sessions().getFirst().blocks();
        var days=java.time.DayOfWeek.values();
        var times=new EnumMap<java.time.DayOfWeek,Integer>(java.time.DayOfWeek.class);
        when(r.sessionSeconds()).thenReturn(times);
        var slots=new ArrayList<Availability>();
        var sessions=new ArrayList<Session>();
        when(c.availability()).thenReturn(slots);
        when(plan.sessions()).thenReturn(sessions);
        for(int i=0;i<6;i++) {
            slots.add(new Availability(days[i],30+i));
            sessions.add(new Session(days[i],block));
            times.put(days[i],60*(30+i));
            if(i==0)continue;
            when(c.requestedDays()).thenReturn(i+1);
            when(c.preferredFrequency()).thenReturn(i+1);
            var view=PrescriptionGeneration.preview(c,r,true,RecoveryPolicy.State.READY);
            assertTrue(view.complementary());
            assertEquals(i+1,view.days().size());
            assertTrue(view.days().getLast().sets()>0);
            if(i!=2)assertThrows(ResponseStatusException.class,()->routes.select(c,RecoveryPolicy.State.READY));
        }
        sessions.subList(2,6).clear();
        var alternative=PrescriptionGeneration.preview(c,r,false,RecoveryPolicy.State.REDUCED);
        assertTrue(alternative.reduced());
        assertEquals(2,alternative.days().size());
        assertEquals(6,alternative.requested());
        var review = mock(com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.HybridReview.class);
        var weeks = java.util.stream.IntStream.rangeClosed(1,4).mapToObj(i ->
                new com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.Week(i,"Rever",12,96,1800)).toList();
        when(review.weeks()).thenReturn(weeks);
        var proposed = alternative.withReview(review);
        assertEquals(weeks, proposed.weeks());
        assertEquals(alternative.days(), proposed.days());
        assertTrue(proposed.reduced());
        assertTrue(alternative.weeks().isEmpty());
        assertThrows(ResponseStatusException.class,()->PrescriptionGeneration.preview(c,r,false,RecoveryPolicy.State.SUSPEND));
        assertThrows(ResponseStatusException.class,()->PrescriptionGeneration.preview(c,r,true,RecoveryPolicy.State.UNKNOWN));
        when(c.readiness().assessedEntry()).thenReturn(true);
        assertEquals(2,PrescriptionGeneration.preview(c,r,true,RecoveryPolicy.State.UNKNOWN).days().size());
        assertThrows(ResponseStatusException.class,()->routes.select(c,RecoveryPolicy.State.UNKNOWN));
        times.put(days[0],1801);
        assertThrows(ResponseStatusException.class,()->PrescriptionGeneration.preview(c,r,false,RecoveryPolicy.State.READY));
    }
}
