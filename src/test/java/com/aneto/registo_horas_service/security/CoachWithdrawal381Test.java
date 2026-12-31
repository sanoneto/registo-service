package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.server.ResponseStatusException;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachWithdrawal381Test {
    private final UUID owner=UUID.randomUUID();
    private final TrainingBearerIdentity identity=mock(TrainingBearerIdentity.class);
    private final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    private final CoachPrivacyController controller=new CoachPrivacyController(identity,auth,mock(DataSource.class),35);
    private final CoachHistoryController history=new CoachHistoryController(identity,auth,null,null,
        mock(DataSource.class),mock(CoachSubscriptions.class),"2000-01-01T00:00:00Z","",35,owner.toString());

    private int status(String verb, String method, boolean authenticated) throws Exception {
        class Routes extends InterceptorRegistry {
            List<Object> mapped(){return getInterceptors();}
        }
        var registry=new Routes();
        new TrialExpiryGuard(null){
            @Override boolean entitled(UUID actor,String plan){return false;}
        }.addInterceptors(registry);
        var request=new MockHttpServletRequest(verb,"/api/v1/training/coach/consent");
        if(authenticated) request.setUserPrincipal(owner::toString);
        var response=new MockHttpServletResponse();
        var handler=new HandlerMethod(method.equals("withdraw") ? controller : history,method,String.class,Authentication.class);
        org.springframework.web.util.ServletRequestPathUtils.parseAndCache(request);
        for(Object route:registry.mapped()){
            var interceptor=(MappedInterceptor)route;
            if(interceptor.matches(request)) interceptor.preHandle(request,response,handler);
        }
        return response.getStatus();
    }

    @Test void onlyResolvedWithdrawalMayProceedAfterLoss() throws Exception {
        assertEquals(200,status("DELETE","withdraw",true));
        assertEquals(401,status("DELETE","withdraw",false));
        assertEquals(403,status("GET","withdraw",true));
        assertEquals(403,status("DELETE","eligible",true));
    }

    @Test void anotherSessionCannotWithdraw(){
        var actor=new UsernamePasswordAuthenticationToken(owner.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(identity.authenticate("test")).thenReturn(actor);
        when(auth.requireIdentity(actor)).thenReturn(actor.getName());
        var other=new UsernamePasswordAuthenticationToken(UUID.randomUUID().toString(),null,List.of());
        assertEquals(403,assertThrows(ResponseStatusException.class,()->controller.withdraw("test",other)).getStatusCode().value());
        assertEquals(401,assertThrows(ResponseStatusException.class,()->controller.withdraw("missing",actor)).getStatusCode().value());
    }
}
