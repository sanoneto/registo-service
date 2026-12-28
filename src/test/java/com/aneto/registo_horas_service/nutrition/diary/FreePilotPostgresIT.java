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

class FreePilotPostgresIT {
    @Test void isolatedPilot() throws Exception {
        int port=Integer.parseInt(System.getenv("PILOT_TEST_PORT"));
        var ds=new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+port+"/nutrition_isolated","postgres",System.getenv("PILOT_TEST_PASSWORD"));
        var db=JdbcClient.create(ds);
        db.sql("create schema registos").update();
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V55__nutrition_free_pilot.sql")).execute(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        UUID a=UUID.randomUUID(),id=UUID.randomUUID();
        String notice=FreePilot.NOTICE;
        var p=new FreePilot(db,a,false,notice);
        assertThrows(IllegalStateException.class,()->new FreePilot(db,a,true,notice));
        assertThrows(IllegalStateException.class,()->new FreePilot(db,a,false,""));
        assertThrows(ResponseStatusException.class,()->p.members(id));
        assertThrows(ResponseStatusException.class,()->p.manage(a,new FreePilot.Invite(id,false,true)));
        tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(id,true,true)));
        for(int i=1;i<20;i++)tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(UUID.randomUUID(),true,true)));
        assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(UUID.randomUUID(),true,true))));
        assertEquals(20,p.members(a).size());
        var key=UUID.randomUUID();
        Runnable send=()->tx.executeWithoutResult(s->p.reservePlus(id,key));
        assertThrows(ResponseStatusException.class,send::run);
        assertThrows(ResponseStatusException.class,()->p.consent(id,"v0",true));
        tx.executeWithoutResult(s->p.consent(id,notice,true));
        send.run();
        assertThrows(ResponseStatusException.class,send::run);
        tx.executeWithoutResult(s->p.settlePlus(id,key,10,5,120,false));
        assertEquals(149,p.quota(id).remaining());
        tx.executeWithoutResult(s->p.consent(id,notice,false));
        assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->p.reservePlus(id,UUID.randomUUID())));
        tx.executeWithoutResult(s->p.consent(id,notice,true));
        db.sql("insert into registos.nutrition_pilot_usage(owner_id,request_id,reserved_at,notice) select ?,gen_random_uuid(),now(),? from generate_series(1,148)").params(id,notice).update();
        UUID other=p.members(a).get(1);
        db.sql("insert into registos.nutrition_pilot_usage(owner_id,request_id,reserved_at,notice) select ?,gen_random_uuid(),now()-interval '10 minutes',? from generate_series(1,2850)").params(other,notice).update();
        tx.executeWithoutResult(s->p.consent(other,notice,true));
        try(var pool=Executors.newFixedThreadPool(8)){
            var tasks=new ArrayList<Callable<Integer>>();
            for(int i=0;i<8;i++)tasks.add(()->{
                try {tx.executeWithoutResult(s->p.reservePlus(id,UUID.randomUUID()));return 1;}
                catch(ResponseStatusException ex){assertEquals(429,ex.getStatusCode().value());return 0;}
            });
            int ok=0;
            for(var result:pool.invokeAll(tasks))ok+=result.get();
            assertEquals(1,ok);
        }
        assertEquals(0,p.quota(id).remaining());
        assertEquals(15000000L,db.sql("select sum(reserved_micro) from registos.nutrition_pilot_usage").query(Long.class).single());
        db.sql("update registos.nutrition_pilot_usage set reserved_at=now()-interval '33 days' where owner_id=?").param(other).update();
        assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->p.reservePlus(id,UUID.randomUUID())));
        var breach=UUID.randomUUID();
        tx.executeWithoutResult(s->p.reservePlus(other,breach));
        tx.executeWithoutResult(s->p.settlePlus(other,breach,1,1,4501,false));
        assertThrows(ResponseStatusException.class,()->tx.executeWithoutResult(s->p.reservePlus(other,UUID.randomUUID())));
        tx.executeWithoutResult(s->p.manage(a,new FreePilot.Invite(id,false,false)));
        assertFalse(p.invited(id));
        assertThrows(ResponseStatusException.class,()->p.quota(id));
    }
}
