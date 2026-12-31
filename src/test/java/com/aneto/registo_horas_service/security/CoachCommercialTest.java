package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingHistoryService;
import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachCommercialTest {
    private final UUID account=UUID.randomUUID();
    private final TrainingBearerIdentity identity=mock(TrainingBearerIdentity.class);
    private final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    private final CoachSubscriptions subs=mock(CoachSubscriptions.class);

    private AnnotationConfigApplicationContext context(Map<String,Object> settings){
        var ctx=new AnnotationConfigApplicationContext();
        ctx.getEnvironment().setActiveProfiles("production");
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",settings));
        var beans=ctx.getBeanFactory();
        beans.registerSingleton("identity",identity);
        beans.registerSingleton("auth",auth);
        beans.registerSingleton("subs",subs);
        beans.registerSingleton("db",mock(DataSource.class));
        beans.registerSingleton("history",mock(TrainingHistoryService.class));
        beans.registerSingleton("diary",mock(CoachDiaryReader.class));
        ctx.register(CoachHistoryController.class,CoachPrivacyController.class);
        ctx.refresh();
        return ctx;
    }

    @Test void defaultExposesOnlyPrivacy(){
        try(var ctx=context(Map.of())){
            assertTrue(ctx.getBeansOfType(CoachHistoryController.class).isEmpty());
            assertNotNull(ctx.getBean(CoachPrivacyController.class));
        }
    }

    @Test void noWildcardsOrPartialParsing(){
        for(String invalid:List.of("", "*", account+",*", account+",", "1-1-1-1-1"))
            assertTrue(CoachHistoryController.allowlist(invalid).isEmpty());
    }

    @Test void accessRequiresBothCohortAndCurrentRightsWithoutPreview(){
        var plan=UUID.randomUUID();
        try(var ctx=context(Map.of("coach.local.enabled","true","training.progression.preview","false",
                "coach.local.accounts",UUID.randomUUID()+", "+account,"coach.local.product","FIT",
                "coach.local.until","2099-01-01T00:00:00Z"))){
            var controller=ctx.getBean(CoachHistoryController.class);
            for(UUID id:List.of(UUID.randomUUID(),account)){
                var actor=new UsernamePasswordAuthenticationToken(id.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
                when(identity.authenticate("test")).thenReturn(actor);
                when(auth.requireIdentity(actor)).thenReturn(actor.getName());
                if(account.equals(id)){
                    when(subs.plans(id,"FIT")).thenReturn(Set.of(plan)).thenReturn(Set.of());
                    assertEquals(Set.of(plan),controller.eligible("test",actor).getBody());
                }
                assertEquals(Set.of(),controller.eligible("test",actor).getBody());
            }
            verify(subs,times(2)).plans(account,"FIT");
            verifyNoMoreInteractions(subs);
        }
    }
}
