package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachPrivacy382Test {
    @EnableScheduling static class Schedule {}
    @Test @EnabledIfEnvironmentVariable(named="PG382_TEST",matches=".+")
    void disabledStillPurgesAndWithdraws() throws Exception {
        var ds=new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:58432/test382","postgres",System.getenv("PG382_TEST"));
        var db=new JdbcTemplate(ds);
        var owner=UUID.randomUUID().toString();
        var key=CoachPrivacyController.key(owner);
        db.update("INSERT INTO coach_local.privacy_event(account_key,notice,granted,proof_id,recorded_at) VALUES (?, 'test',true,gen_random_uuid(),now()-interval '36 days'),(?, 'test',true,gen_random_uuid(),now())",key,key);
        db.update("INSERT INTO coach_local.adult VALUES (?,gen_random_uuid(),now()-interval '1 minute')",key);
        var options=new Properties();
        options.setProperty("options","-c role=pa_horas_backend");
        ds.setConnectionProperties(options);
        var identity=mock(TrainingBearerIdentity.class);
        var auth=mock(TrainingExecutionAuthorization.class);
        var actor=new UsernamePasswordAuthenticationToken(owner,null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(identity.authenticate("synthetic")).thenReturn(actor);
        when(auth.requireIdentity(actor)).thenReturn(owner);
        try(var ctx=new AnnotationConfigApplicationContext()){
            ctx.getEnvironment().setActiveProfiles("dev");
            ctx.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("off",Map.of("coach.local.enabled","false","training.progression.preview","false")));
            ctx.registerBean(DataSource.class,()->ds);
            ctx.getBeanFactory().registerSingleton("auth",auth);
            ctx.getBeanFactory().registerSingleton("identity",identity);
            ctx.register(Schedule.class,CoachPrivacyController.class,CoachHistoryController.class);
            ctx.refresh();
            assertTrue(ctx.getBeansOfType(CoachHistoryController.class).isEmpty());
            for(int i=0;i<100 && db.queryForObject("SELECT count(*) FROM coach_local.adult WHERE account_key=?",Integer.class,key)>0;i++) Thread.sleep(50);
            assertEquals(0,db.queryForObject("SELECT count(*) FROM coach_local.adult WHERE account_key=?",Integer.class,key));
            assertEquals(1,db.queryForObject("SELECT count(*) FROM coach_local.privacy_event WHERE account_key=?",Integer.class,key));
            assertEquals(204,ctx.getBean(CoachPrivacyController.class).withdraw("synthetic",actor).getStatusCode().value());
            assertEquals(false,db.queryForObject("SELECT granted FROM coach_local.privacy_event WHERE account_key=? ORDER BY revision DESC LIMIT 1",Boolean.class,key));
        }
    }
}
