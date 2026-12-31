package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachPilotCheckTest {
    @Test void refusesSpecialistAndWrongHandleBeforeReadingProof() {
        var id=UUID.randomUUID();
        var db=mock(DataSource.class);
        var auth=mock(TrainingBearerIdentity.class);
        var rights=mock(TrainingExecutionAuthorization.class);
        var api=new CoachHistoryController(auth,rights,null,null,db,null,
                "1970-01-01T00:00:00Z","",35,id.toString());
        var env=new MockEnvironment().withProperty("coach.local.pilot.enabled","true");
        env.setActiveProfiles("dev");
        api.configurePilot(env,db);
        for(String role:List.of("ROLE_ESPECIALISTA","ROLE_USER")) {
            var actor=new UsernamePasswordAuthenticationToken(id,null,List.of(new SimpleGrantedAuthority(role)));
            actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("unrelated"));
            when(auth.authenticate("test")).thenReturn(actor);
            when(rights.requireIdentity(actor)).thenReturn(id.toString());
            var error=assertThrows(ResponseStatusException.class,()->api.checkPilot("test",actor,"{}"));
            assertEquals(403,error.getStatusCode().value());
        }
        verifyNoInteractions(db);
    }
}
