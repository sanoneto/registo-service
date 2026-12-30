package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.dto.response.*;
import com.aneto.registo_horas_service.planos.modelos.TrainingSessionObservation;
import com.aneto.registo_horas_service.planos.repository.TrainingSessionObservationRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import java.nio.file.*;
import java.util.*;
import java.time.*;
import static com.aneto.registo_horas_service.security.CoachHistoryController.Scope.*;
import static com.aneto.registo_horas_service.security.CoachHistory.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties={"spring.jpa.hibernate.ddl-auto=none","spring.flyway.enabled=false","spring.jpa.show-sql=false"},showSql=false)
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class CoachHistory36PostgresIT {
    @Autowired JdbcTemplate db;
    @Autowired TrainingSessionObservationRepository observations;
    final Instant now=Instant.parse("2026-06-08T10:00:00Z");
    final UUID owner=UUID.randomUUID(),other=UUID.randomUUID(),plan=UUID.randomUUID();

    void record(UUID account,UUID id){
        var at=now.minusSeconds(86400);
        var details=new Details(null,null,null,Completion.INCOMPLETE,null,null,List.of());
        var row=new Session(UUID.randomUUID(),id,"v","A",at,LocalDate.of(2026,6,1),at,account.toString(),details);
        observations.saveAndFlush(new TrainingSessionObservation(account.toString(),"fake",row));
    }
    @Test void ownerConsentRevocationAndReadOnlyHistory() throws Exception {
        assertEquals("coach_test",db.queryForObject("select current_database()",String.class));
        db.execute("create schema registos");
        db.execute(Files.readString(Path.of("src/main/resources/db/migration/V8__record_training_session_observations.sql")));
        db.execute(Files.readString(Path.of("dev/coach/setup.sql")));
        record(owner,plan);
        record(other,plan);
        record(owner,UUID.randomUUID());
        var actor=new UsernamePasswordAuthenticationToken(owner.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("synthetic"));
        var id=mock(TrainingBearerIdentity.class);
        when(id.authenticate("session")).thenReturn(actor);
        var auth=mock(TrainingExecutionAuthorization.class);
        when(auth.requireIdentity(actor)).thenReturn(actor.getName());
        var p=PlanoResponseDTO.builder().clienteId(owner).aprovadoPor(other).aprovadoEm(now.minusSeconds(6000000))
            .disponivel(true).contaAssociada(true).build();
        var content=new TrainingPlanResponse();
        when(auth.requirePlanRead(plan.toString(),actor)).thenReturn(p);
        when(auth.loadPlan(plan,false)).thenReturn(p);
        when(auth.requireExecutionSnapshot(p,actor,false)).thenReturn(content);
        var history=new TrainingHistoryService(auth,null,observations,new ObjectMapper().findAndRegisterModules());
        var diary=mock(CoachDiaryReader.class);
        var clock=Clock.fixed(now,ZoneOffset.UTC);
        String key=CoachSimulation.digest("COACH_SIM/"+owner);
        var privacy=new CoachPrivacy(db.getDataSource(),clock,new CoachPremium(key),35);
        var api=new CoachHistoryController(id,auth,history,diary,privacy,now.plusSeconds(60),clock);
        assertThrows(ResponseStatusException.class,()->api.report("session",actor,plan,TRAINING,Draft.NONE));
        var proof=UUID.randomUUID();
        db.update("insert into coach_sim.adult values(?,?,?)",key,proof,now.plusSeconds(3600).atOffset(ZoneOffset.UTC));
        db.update("insert into coach_sim.privacy_event(account_key,notice,granted,proof_id,recorded_at) values(?,?,true,?,?)",
            key,privacy.status(key).notice(),proof,now.atOffset(ZoneOffset.UTC));
        var response=api.report("session",actor,plan,TRAINING,Draft.NONE);
        assertEquals("no-store",response.getHeaders().getCacheControl());
        assertEquals(1,response.getBody().comparisons().getFirst().current().sessions());
        verifyNoInteractions(diary);
        p.setClienteId(other);
        assertThrows(ResponseStatusException.class,()->api.report("session",actor,plan,TRAINING,Draft.NONE));
        p.setClienteId(owner);
        when(diary.read(eq(actor),eq(plan),any(),any())).thenAnswer(call->{
            db.update("insert into coach_sim.privacy_event(account_key,notice,granted,recorded_at) values(?,?,false,?)",
                key,privacy.status(key).notice(),now.atOffset(ZoneOffset.UTC));
            return List.of();
        });
        when(diary.allowed(actor)).thenReturn(true);
        assertThrows(ResponseStatusException.class,()->api.report("session",actor,plan,TRAINING_AND_DIARY,Draft.NONE));
        assertNull(privacy.permit(key));
        assertEquals(0,db.queryForObject("select count(*) from coach_sim.requests",Integer.class));
        assertEquals(3,observations.count());
    }
}
