package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachLocal38Test {
    private final UUID owner=UUID.randomUUID();
    private final CoachSubscriptions subs=mock(CoachSubscriptions.class);
    private final TrainingBearerIdentity identity=mock(TrainingBearerIdentity.class);
    private final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    private final UsernamePasswordAuthenticationToken actor=new UsernamePasswordAuthenticationToken(
        owner.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
    private CoachHistoryController controller(String product,String until){
        when(identity.authenticate("test")).thenReturn(actor);
        when(auth.requireIdentity(actor)).thenReturn(actor.getName());
        return new CoachHistoryController(identity,auth,null,null,mock(DataSource.class),subs,until,product,35,owner.toString());
    }
    @Test void disabledUnlessProductAndWindowAreExplicit(){
        assertEquals(Set.of(),controller("","2099-01-01T00:00:00Z").eligible("test",actor).getBody());
        assertEquals(Set.of(),controller("FIT","2000-01-01T00:00:00Z").eligible("test",actor).getBody());
        verifyNoInteractions(subs);
    }
    @Test void foreignPlanDeniedBeforeHistoryAndConsent(){
        var c=controller("FIT","2099-01-01T00:00:00Z");
        when(subs.plans(owner,"FIT")).thenReturn(Set.of(UUID.randomUUID()));
        var e=assertThrows(ResponseStatusException.class,()->c.report("test",actor,UUID.randomUUID(),
            CoachHistoryController.Scope.TRAINING_AND_DIARY,CoachHistory.Draft.NONE));
        assertEquals(403,e.getStatusCode().value());
        verify(subs).plans(owner,"FIT");
    }
    @Test void principalMustMatchBearer(){
        var c=controller("FIT","2099-01-01T00:00:00Z");
        var other=new UsernamePasswordAuthenticationToken("other",null,List.of());
        assertEquals(403,assertThrows(ResponseStatusException.class,()->c.eligible("test",other)).getStatusCode().value());
        verifyNoInteractions(subs);
    }
    @Test void cannotConsentWithoutSubscription(){
        var c=controller("FIT","2099-01-01T00:00:00Z");
        var body="{\"action\":\"GRANT\",\"notice\":\"summary-local-v1-35\",\"revision\":\"0\"}";
        assertEquals(403,assertThrows(ResponseStatusException.class,()->c.privacy("test",actor,
            body.getBytes(java.nio.charset.StandardCharsets.UTF_8))).getStatusCode().value());
    }
}
