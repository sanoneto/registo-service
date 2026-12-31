package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="PG39_EMPTY_DEV_PORT",matches="[0-9]{4,5}")
class CoachInternalPilotTest {
    private static final String URL="jdbc:postgresql://127.0.0.1:"+System.getenv("PG39_EMPTY_DEV_PORT")+"/postgres";
    private static final JdbcTemplate admin=new JdbcTemplate(new DriverManagerDataSource(URL,"dev",""));
    private final UUID owner=UUID.randomUUID(), plan=UUID.randomUUID(), proof=UUID.randomUUID();
    private final String key=CoachPrivacyController.key(owner.toString());
    private final TrainingBearerIdentity identity=mock(TrainingBearerIdentity.class);
    private final TrainingExecutionAuthorization auth=mock(TrainingExecutionAuthorization.class);
    private final CoachSubscriptions subs=mock(CoachSubscriptions.class);
    private final DriverManagerDataSource db=new DriverManagerDataSource(URL,"dev","");
    private final UsernamePasswordAuthenticationToken actor=new UsernamePasswordAuthenticationToken(
        owner.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
    private CoachHistoryController controller;

    @BeforeAll static void freshCluster() throws Exception {
        assertTrue(admin.queryForObject("SELECT to_regnamespace('coach_local') IS NULL AND to_regnamespace('registos') IS NULL AND NOT EXISTS (SELECT FROM pg_roles WHERE rolname='pa_horas_backend')",Boolean.class));
        admin.execute("CREATE ROLE pa_horas_backend NOLOGIN");
        admin.execute(Files.readString(Path.of("src/main/resources/db/migration/V56__coach_local_privacy.sql")));
        admin.execute("""
            CREATE SCHEMA registos;
            CREATE TABLE registos.planos(id uuid, cliente_id uuid, retirado_em timestamptz, conta_associada boolean,
              estado_plano text, estado_pedido text, aprovado_em timestamptz, aprovado_por uuid,
              especialista text, data_inicio date, data_fim date);
            CREATE TABLE registos.training_effective_access(plan_id uuid,access_state text,valid_until timestamptz);
            """);
        admin.execute(Files.readString(Path.of("dev/coach/pilot39.sql")));
    }

    private CoachHistoryController configure(String accounts,String... profiles){
        var env=new MockEnvironment().withProperty("coach.local.pilot.enabled","true");
        env.setActiveProfiles(profiles);
        var c=new CoachHistoryController(identity,auth,null,null,db,subs,"2099-01-01T00:00:00Z","FIT",35,accounts);
        c.configurePilot(env,db);
        return c;
    }

    @BeforeEach void setup(){
        admin.execute("TRUNCATE coach_local.dev_pilot");
        var trainer=UUID.randomUUID();
        admin.update("INSERT INTO registos.planos VALUES (?,?,NULL,true,'ATIVO','FINALIZADO',now(),?,?,current_date-1,NULL)",plan,owner,trainer,trainer.toString());
        admin.update("INSERT INTO coach_local.adult VALUES (?,?,now()+interval '35 days')",key,proof);
        admin.update("INSERT INTO coach_local.dev_pilot(account_key,proof_id) VALUES (?,?)",key,proof);
        var properties=new Properties();
        properties.setProperty("options","-c role=pa_horas_backend");
        db.setConnectionProperties(properties);
        actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("bneto"));
        when(identity.authenticate("test")).thenReturn(actor);
        when(auth.requireIdentity(actor)).thenReturn(actor.getName());
        controller=configure(owner.toString(),"dev");
    }

    @AfterEach void noBilling(){verifyNoInteractions(subs);}
    private Set<UUID> plans(){return controller.eligible("test",actor).getBody();}
    private CoachPrivacy.Status decision(String body){return controller.privacy("test",actor,body.getBytes()).getBody();}
    private static final String GRANT="{\"action\":\"GRANT\",\"notice\":\"summary-local-v1-35\",\"revision\":\"0\"}";
    private void denied(){
        var e=assertThrows(ResponseStatusException.class,()->controller.report("test",actor,plan,
            CoachHistoryController.Scope.TRAINING,CoachHistory.Draft.NONE));
        assertEquals(403,e.getStatusCode().value());
        verify(auth,never()).requirePlanRead(anyString(),any());
    }

    @Test void exactIdentityAndIsolatedProfile(){
        assertEquals(Set.of(plan),plans());
        actor.setDetails(null);
        assertTrue(plans().isEmpty());
        actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("other"));
        assertTrue(plans().isEmpty());
        actor.setDetails(new TrainingBearerIdentity.VerifiedUsername("bneto"));
        for(String ids:List.of("",UUID.randomUUID().toString(),owner+","+UUID.randomUUID())){
            controller=configure(ids,"dev");
            assertTrue(plans().isEmpty());
        }
        controller=configure(owner.toString(),"dev","prod");
        assertTrue(plans().isEmpty());
        controller=configure(owner.toString(),"production");
        assertTrue(plans().isEmpty());
    }

    @Test void explicitDecisionAndWithdrawal(){
        assertFalse(decision("{\"action\":\"STATUS\"}").active());
        denied();
        assertTrue(decision(GRANT).active());
        assertNotNull(new CoachPrivacy(db,java.time.Clock.systemUTC(),35).permit(key));
        assertFalse(decision("{\"action\":\"REVOKE\"}").active());
        denied();
        assertEquals(409,assertThrows(ResponseStatusException.class,()->decision(GRANT)).getStatusCode().value());
    }

    @Test void proofRequiredAndBound(){
        admin.update("UPDATE coach_local.adult SET verified_until=now() WHERE account_key=?",key);
        assertTrue(plans().isEmpty());
        assertEquals(403,assertThrows(ResponseStatusException.class,()->decision(GRANT)).getStatusCode().value());
        admin.update("UPDATE coach_local.adult SET proof_id=gen_random_uuid(),verified_until=now()+interval '1 day' WHERE account_key=?",key);
        assertTrue(plans().isEmpty());
        admin.update("DELETE FROM coach_local.adult WHERE account_key=?",key);
        denied();
    }

    @Test void fixedWindowSurvivesRestart(){
        admin.execute("UPDATE coach_local.dev_pilot SET started_at=now()+interval '1 hour'");
        assertTrue(plans().isEmpty());
        admin.execute("UPDATE coach_local.dev_pilot SET started_at=now()-interval '719 hours'");
        assertTrue(decision(GRANT).active());
        admin.execute("UPDATE coach_local.dev_pilot SET started_at=now()-interval '720 hours'");
        controller=configure(owner.toString(),"dev");
        denied();
        assertFalse(decision("{\"action\":\"REVOKE\"}").granted());
        assertFalse(new JdbcTemplate(db).queryForObject("SELECT has_table_privilege(current_user,'coach_local.dev_pilot','UPDATE')",Boolean.class));
    }

    @Test void noPriorConsentOrSecondEnrolment(){
        admin.update("INSERT INTO coach_local.privacy_event(account_key,notice,granted,proof_id,recorded_at) VALUES (?,'summary-local-v1-35',true,?,now()-interval '1 hour')",key,proof);
        denied();
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->admin.update(
            "INSERT INTO coach_local.dev_pilot(account_key,proof_id) VALUES (?,?)",key,proof));
    }

    @Test void blockedPlanAndOperatorRevocation(){
        admin.update("INSERT INTO registos.training_effective_access VALUES (?,'EXPIRED',NULL)",plan);
        assertTrue(plans().isEmpty());
        admin.update("UPDATE registos.training_effective_access SET access_state='ACTIVE' WHERE plan_id=?",plan);
        assertEquals(Set.of(plan),plans());
        admin.execute("UPDATE coach_local.dev_pilot SET revoked_at=now()");
        denied();
    }
}
