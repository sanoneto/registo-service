package com.aneto.registo_horas_service.planos.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.aneto.registo_horas_service.planos.dto.request.BodyAssessment.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.BodyTimeline.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.Source;
import java.util.*;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class BodyTimelineTest {
    Point point(int day,int value,String device){
        return new Point(new Reading(LocalDate.of(2026,1,day),Method.BIA,List.of(new Entry("grip",(double)value,com.aneto.registo_horas_service.planos.dto.request.BodyAssessment.Source.DOCUMENT)),Set.of()),true,device,Condition.STANDARD,null);
    }
    @Test void completionAndEffort(){
        var when=java.time.Instant.parse("2026-03-04T10:00:00Z");
        var done=new SetInput(37L,1L,1,null,10,40,7,3,null,null,true,true,when);
        var missed=new SetInput(37L,1L,2,null,5,20,10,0,null,null,false,false,when);
        var details=new Details("opt",Source.PRACTITIONER_DECLARED,Source.SYSTEM_CALCULATED,
                Completion.INCOMPLETE,Source.PRACTITIONER_DECLARED,new CheckIn(4,3,2,false),
                List.of(new SetRecord(done,8,12,null,1,Set.of()),new SetRecord(missed,8,12,null,1,Set.of())));
        var session=new Session(UUID.randomUUID(),UUID.randomUUID(),"test","A",when,null,when,"test",details);
        var w=BodyTimeline.workout(session);
        assertEquals(session.planId(),w.plan());
        assertEquals(1,w.sets());
        assertEquals(10,w.reps());
        assertEquals(7d,w.effort());
        assertEquals(4,w.fatigue());
        assertTrue(BodyTimeline.interpret(point(2,20,"A"),point(1,25,"A"),List.of(session),false).contains("Reavaliar"));
    }
    @Test void limited(){
        assertTrue(BodyTimeline.interpret(point(2,20,"A"),point(1,25,"A"),List.of(),true).contains("Reavaliar"));
    }
    @Test void incomparable(){
        assertTrue(BodyTimeline.interpret(point(2,20,"B"),point(1,25,"A"),List.of(),true).contains("Comparabilidade"));
    }
    @Test void sameContent(){
        var a=point(1,20,"A").reading();
        var e=new Entry("grip",20d,com.aneto.registo_horas_service.planos.dto.request.BodyAssessment.Source.CORRECTED);
        assertEquals(BodyTimeline.digest(a),BodyTimeline.digest(new Reading(a.date(),a.method(),List.of(e),Set.of())));
        assertNotEquals(BodyTimeline.digest(a),BodyTimeline.digest(point(2,20,"A").reading()));
    }
    @Test void crossAccount(){
        var auth=mock(TrainingExecutionAuthorization.class);
        var actor=mock(Authentication.class);
        when(auth.requireIdentity(actor)).thenReturn(UUID.randomUUID().toString());
        when(auth.inaccessiblePlan()).thenReturn(new org.springframework.security.access.AccessDeniedException("Denied"));
        var repo=mock(BodyMeasurementRepository.class);
        var timeline=new BodyTimeline(repo,null,null,auth,null,null,null);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->timeline.read(UUID.randomUUID(),actor));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,()->timeline.save(UUID.randomUUID(),actor,null));
        verifyNoInteractions(repo);
    }
}