package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachHybrid310.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;
import static com.aneto.registo_horas_service.security.CoachSimulationIT.*;

class CoachHybrid310IT {
    final Clock clock=Clock.fixed(NOW,ZoneOffset.UTC);
    final UUID owner=UUID.randomUUID();
    final String key=digest("COACH_SIM/"+owner);
    final CoachPremium premium=new CoachPremium(key);
    final CoachPrivacy privacy=new CoachPrivacy(db,clock,premium,35);
    final JdbcTemplate sql=new JdbcTemplate(db);
    final Turn turn=new Turn(owner,UUID.randomUUID(),Hint.LOW_CONFIDENCE,false);

    @BeforeAll static void prepare() throws Exception {CoachSimulationIT.setup();}
    @BeforeEach void syntheticConsent(){
        sql.update("insert into coach_sim.adult values (?,?,?)",key,UUID.randomUUID(),NOW.plusSeconds(86400).atOffset(ZoneOffset.UTC));
        privacy.decide(key,true,privacy.status(key).notice(),"0");
    }
    int rows(){return sql.queryForObject("select count(*) from coach_sim.requests where account_key=?",Integer.class,key);}

    @Test void threeRoutesAndIdempotency(){
        var service=new CoachHybrid310(db,clock,premium,NORMAL);
        assertEquals(Choice.ENCOURAGE,service.route(owner,turn));
        assertEquals(Choice.ENCOURAGE,service.route(owner,turn));
        assertEquals(Choice.ORGANISE,service.route(owner,new Turn(owner,UUID.randomUUID(),Hint.ROUTINE_BARRIER,false)));
        assertEquals(Choice.DRAFT,service.route(owner,new Turn(owner,UUID.randomUUID(),Hint.MESSAGE_HELP,false)));
        assertEquals(3,rows());
    }

    @Test void isolationSafetyAndRevocation(){
        var calls=new AtomicInteger();
        var service=new CoachHybrid310(db,clock,premium,NORMAL,b->{calls.incrementAndGet();return null;});
        assertEquals(Choice.LOCAL,service.route(UUID.randomUUID(),turn));
        assertEquals(Choice.LOCAL,service.route(owner,new Turn(owner,turn.command(),turn.hint(),true)));
        assertEquals(Choice.LOCAL,service.route(owner,new Turn(owner,turn.command(),Hint.LOCAL,false)));
        privacy.decide(key,false,"","");
        assertEquals(Choice.LOCAL,service.route(owner,turn));
        assertEquals(0,calls.get());
        assertEquals(0,rows());
    }

    @Test void rejectUnexpectedOutputAndMinimise(){
        var calls=new AtomicInteger();
        var service=new CoachHybrid310(db,clock,premium,NORMAL,b->{
            if(new String(b,UTF_8).equals("LOW_CONFIDENCE"))calls.incrementAndGet();
            return "ENCOURAGE change plan".getBytes(UTF_8);
        });
        assertEquals(Choice.LOCAL,service.route(owner,turn));
        assertEquals(1,calls.get());
        assertEquals("INVALID",sql.queryForObject("select state from coach_sim.requests where account_key=?",String.class,key));
    }

    @Test void revokedDuringSimulation(){
        var service=new CoachHybrid310(db,clock,premium,NORMAL,b->{
            privacy.decide(key,false,"","");
            return "ENCOURAGE".getBytes(UTF_8);
        });
        assertEquals(Choice.LOCAL,service.route(owner,turn));
        assertFalse(privacy.status(key).active());
    }

    @Test void capAndQuota(){
        var zero=new Limits(0,0,1,NORMAL.expiry(),2000);
        assertEquals(Choice.LOCAL,new CoachHybrid310(db,clock,premium,zero).route(owner,turn));
        assertEquals(0,rows());
        var one=new Limits(5000000,200000,1,NORMAL.expiry(),2000);
        var service=new CoachHybrid310(db,clock,premium,one);
        assertEquals(Choice.ENCOURAGE,service.route(owner,turn));
        assertEquals(Choice.LOCAL,service.route(owner,new Turn(owner,UUID.randomUUID(),Hint.MESSAGE_HELP,false)));
        assertEquals(1,rows());
    }
}
