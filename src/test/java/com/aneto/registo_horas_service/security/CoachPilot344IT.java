package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;
import static com.aneto.registo_horas_service.security.CoachPilot341IT.*;

class CoachPilot344IT {
    final UUID id=UUID.randomUUID();
    final CoachPilot341IT mock=new CoachPilot341IT();

    @BeforeAll static void prepare() throws Exception {
        CoachPilot341IT.setup();
        db.execute(java.nio.file.Files.readString(java.nio.file.Path.of("dev/coach/pilot343.sql")));
    }
    @BeforeEach void fund(){
        db.update("INSERT INTO coach_pilot.budget VALUES(?,?,now()+interval '1 hour',false)",id,25000);
    }
    CoachPilotRun restart(){return new CoachPilotRun(new CoachPilotLedger(source),id);}
    int count(){return db.queryForObject("SELECT count(*) FROM coach_pilot.reservation WHERE pilot=?",Integer.class,id);}

    @Test void raceAtTenAcrossRestarts() throws Exception {
        for(int i=0;i<9;i++) restart().simulate(UUID.randomUUID(),Fixture.SINGLE,mock.fake);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var jobs=new java.util.ArrayList<Future<Boolean>>();
            for(int i=0;i<8;i++) jobs.add(pool.submit(()->{
                try {restart().simulate(UUID.randomUUID(),Fixture.SINGLE,mock.fake);return true;}
                catch(IOException refused){return false;}
            }));
            int wins=0;
            for(var job:jobs) if(job.get()) wins++;
            assertEquals(1,wins);
        }
        assertFalse(new CoachPilotLedger(source).open(id));
        db.update("UPDATE coach_pilot.budget SET stopped=false WHERE pilot=?",id);
        assertThrows(IOException.class,()->restart().simulate(UUID.randomUUID(),Fixture.SINGLE,mock.fake));
        assertEquals(10,count());
        assertEquals(10,mock.calls.get());
    }

    @Test void uncertainFailureNeverRetried(){
        var calls=new AtomicInteger();
        CoachPilotHttps.MockExchange timeout=req->{calls.incrementAndGet();throw new IOException();};
        for(int i=0;i<2;i++)
            assertThrows(IOException.class,()->restart().simulateHttps(UUID.randomUUID(),Fixture.SINGLE,timeout));
        assertEquals(1,calls.get());
        assertEquals(1,count());
        assertEquals("UNKNOWN",db.queryForObject("SELECT state FROM coach_pilot.reservation WHERE pilot=?",String.class,id));
    }

    @Test void crashBeforeSettlementBlocksRestart(){
        assertTrue(new CoachPilotLedger(source).reserve(id,UUID.randomUUID(),Fixture.SINGLE));
        assertThrows(IOException.class,()->restart().simulate(UUID.randomUUID(),Fixture.SINGLE,mock.fake));
        assertEquals(1,count());
        assertEquals(0,mock.calls.get());
    }

    @Test void rejectExcessInputAndCombinedReasoning() throws Exception {
        var response=new String(mock.fake.generate(new byte[0]),java.nio.charset.StandardCharsets.UTF_8);
        assertThrows(IOException.class,()->decode(Fixture.SINGLE,response.replace("100","2001").replace("120","2021").getBytes()));
        assertThrows(IOException.class,()->decode(Fixture.SINGLE,response.replace("120","357").getBytes()));
        assertEquals(1768,decode(Fixture.SINGLE,response.replace("100","2000").replace("120","2256").getBytes()).cost());
    }

    @Test void limitsAndReplay() throws Exception {
        assertEquals(25000,10*HOLD);
        assertEquals(0,AUTHORIZED_MICRO_EUR);
        for(var f:Fixture.values()){
            var bytes=encode(f);
            assertTrue(bytes.length<=768);
            var config=new com.fasterxml.jackson.databind.ObjectMapper().readTree(bytes).path("generationConfig");
            assertEquals(256,config.path("maxOutputTokens").asInt());
            assertEquals("MINIMAL",config.at("/thinkingConfig/thinkingLevel").asText());
        }
        var publisher=CoachPilotHttps.request(Fixture.SINGLE,"synthetic_dev_key_not_valid".getBytes()).bodyPublisher().orElseThrow();
        var deliveries=new AtomicInteger();
        var errors=new AtomicInteger();
        for(int i=0;i<2;i++) publisher.subscribe(new Flow.Subscriber<java.nio.ByteBuffer>(){
            public void onSubscribe(Flow.Subscription s){s.request(Long.MAX_VALUE);}
            public void onNext(java.nio.ByteBuffer b){deliveries.incrementAndGet();}
            public void onComplete(){}
            public void onError(Throwable e){errors.incrementAndGet();}
        });
        assertEquals(1,deliveries.get());
        assertEquals(1,errors.get());
    }
}
