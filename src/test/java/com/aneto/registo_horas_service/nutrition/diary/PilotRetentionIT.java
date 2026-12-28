package com.aneto.registo_horas_service.nutrition.diary;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class PilotRetentionIT {
    @Test void retentionBoundaries() throws Exception {
        int port=Integer.parseInt(System.getenv("PILOT_TEST_PORT"));
        var ds=new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+port+"/nutrition_isolated","postgres",System.getenv("PILOT_TEST_PASSWORD"));
        var db=JdbcClient.create(ds);
        db.sql("create schema registos").update();
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V55__nutrition_free_pilot.sql")).execute(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        UUID a=UUID.randomUUID(),id=UUID.randomUUID();
        String notice=FreePilot.NOTICE;
        var p=new FreePilot(db,a,false,notice);
        var job=new PilotRetention(db);
        var now=java.time.OffsetDateTime.parse("2028-03-31T12:00Z");
        tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(id,true,true)));
        tx.executeWithoutResult(s->p.consent(id,notice,true));
        tx.executeWithoutResult(s->p.consent(id,notice,false));
        tx.executeWithoutResult(s->p.consent(id,notice,false));
        tx.executeWithoutResult(s->p.consent(id,notice,true));
        tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(id,false,false)));
        tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(id,true,true)));
        assertEquals(2,db.sql("select count(*) from registos.nutrition_consent_proof where notice=? and owner_id=?").params(notice,id).query(Integer.class).single());
        db.sql("update registos.nutrition_consent_proof set accepted_at=?,withdrawn_at=?")
            .params(now.minusMonths(13),now.minusMonths(12)).update();
        db.sql("insert into registos.nutrition_pilot_usage(owner_id,request_id,reserved_at,notice) select ?,gen_random_uuid(),?,? from generate_series(1,150)")
            .params(id,now.minusDays(30),notice).update();
        tx.executeWithoutResult(s->job.expireAt(now.minusSeconds(1)));
        assertEquals(150,count(db,"pilot_usage"));
        assertEquals(2,count(db,"consent_proof"));
        tx.executeWithoutResult(s->job.expireAt(now));
        tx.executeWithoutResult(s->job.expireAt(now));
        assertEquals(0,count(db,"pilot_usage"));
        assertEquals(0,count(db,"consent_proof"));
        assertEquals(150,db.sql("select used from registos.nutrition_month_count").query(Integer.class).single());
        assertEquals(750000L,db.sql("select held from registos.nutrition_budget_tail").query(Long.class).single());
        tx.executeWithoutResult(s->job.expireAt(now.plusDays(1)));
        assertEquals(0,count(db,"month_count"));
        assertEquals(1,count(db,"budget_tail"));
        tx.executeWithoutResult(s->job.expireAt(now.plusDays(3)));
        assertEquals(0,count(db,"budget_tail"));
        tx.executeWithoutResult(s->p.consent(id,notice,true));
        tx.executeWithoutResult(s->p.reservePlus(id,UUID.randomUUID()));
        assertEquals(149,p.quota(id).remaining());
        db.sql("insert into registos.nutrition_budget_tail values (now(),14995000)").update();
        assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->p.reservePlus(id,UUID.randomUUID())));
        db.sql("update registos.nutrition_pilot_usage set breach=true,reserved_at=now()-interval '34 days'").update();
        tx.executeWithoutResult(s->job.expire());
        assertEquals(1,count(db,"budget_stop"));
        assertEquals(0,count(db,"pilot_usage"));
    }
    private int count(JdbcClient db,String suffix){
        return db.sql("select count(*) from registos.nutrition_"+suffix).query(Integer.class).single();
    }
}
