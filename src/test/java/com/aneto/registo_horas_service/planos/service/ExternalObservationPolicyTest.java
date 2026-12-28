package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ExternalObservationPolicyTest {
    private final ExternalObservationPolicy policy=new ExternalObservationPolicy();
    private final Instant now=Instant.parse("2026-12-28T15:00:00Z");
    private ObservedSession session(int hours,String ref,int effort,int sets) {
        return new ObservedSession(now.minus(Duration.ofHours(hours)),ref,"Movimento controlado na fase excêntrica",
                sets,effort,3,2,4,1,true,true,true,true,true);
    }
    private InitialAssessment evidence(ObservedSession... rows){
        var e=new ExternalEvidence("demo","advanced_2_5y","Registo técnico de treino acompanhado",List.of(rows),true,true,true);
        return new InitialAssessment(LocalDate.of(2026,12,28),true,true,true,true,e);
    }
    private void denied(ObservedSession... rows) {
        assertThrows(ResponseStatusException.class,()->policy.assess(evidence(rows),now,false));
    }
    @Test void reservationConfinedToExactSubjectActorAndNewPlanEvenOnFailure() {
        assertThrows(IllegalStateException.class, () -> ExternalObservationPolicy.generate("client","pro","plan", () -> {
            assertTrue(ExternalObservationPolicy.reserved("client","pro",null));
            assertTrue(ExternalObservationPolicy.reserved("client","pro","plan"));
            assertFalse(ExternalObservationPolicy.reserved("other","pro","plan"));
            assertFalse(ExternalObservationPolicy.reserved("client","other","plan"));
            assertFalse(ExternalObservationPolicy.reserved("client","pro","old"));
            throw new IllegalStateException();
        }));
        assertFalse(ExternalObservationPolicy.reserved("client","pro","plan"));
    }
    @Test void noFabricatedHistoryOrPerformance(){
        var v=policy.assess(evidence(session(240,"A-1",7,12),session(48,"A-2",7,12)),now,false);
        assertEquals(RecoveryPolicy.State.READY,v.state());
        assertNull(v.averageRpe());
        assertTrue(v.directTrainingDays().isEmpty());
        assertEquals(12,v.recentCompletedSets());
    }
    @Test void evidenceCannotReplaceExistingHistory(){
        var a=evidence(session(240,"A-1",7,12),session(48,"A-2",7,12));
        assertThrows(ResponseStatusException.class,()->policy.assess(a,now,true));
    }
    @Test void rejectsMissingDuplicateExpiredOrFuture(){
        var a=session(240,"A-1",7,12);
        denied();denied(a);denied(a,a);denied(a,session(48,"a-1",7,12));
        denied(a,session(-2,"A-2",7,12));denied(a,session(168,"A-2",7,12));
        denied(session(672,"A-1",7,12),session(48,"A-2",7,12));
    }
    @Test void effortShortRestAndVolumeBlock(){
        var a=session(240,"A-1",7,12);
        denied(a,session(48,"A-2",8,12));denied(a,session(23,"A-2",7,12));
        denied(a,session(48,"A-2",7,16));
    }
}
