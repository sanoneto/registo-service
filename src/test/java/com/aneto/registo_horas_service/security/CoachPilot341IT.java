package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

class CoachPilot341IT {
    static final DriverManagerDataSource source=new DriverManagerDataSource();
    static final JdbcTemplate db=new JdbcTemplate(source);
    final UUID pilot=UUID.randomUUID();
    final AtomicInteger calls=new AtomicInteger();
    final Simulator fake=body->{
        calls.incrementAndGet();
        return """
            {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"[0]"}]}}],
             "usageMetadata":{"promptTokenCount":100,"totalTokenCount":120}}
            """.getBytes(StandardCharsets.UTF_8);
    };
    @BeforeAll static void setup() throws Exception {
        String url=System.getenv("COACH_TEST_DB");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test"));
        source.setUrl(url);
        source.setUsername("dev");
        source.setPassword(System.getenv("COACH_TEST_PASSWORD"));
        assertTrue(db.queryForObject("SELECT to_regnamespace('coach_pilot') IS NULL",Boolean.class));
        db.execute(Files.readString(Path.of("dev/coach/pilot341.sql")));
    }

    CoachPilotRun run() {return new CoachPilotRun(new CoachPilotLedger(source),pilot);}
    void start(int cap) {
        db.update("INSERT INTO coach_pilot.budget VALUES(?,?,now()+interval '1 hour',false)",pilot,cap);
    }
    long spent() {
        return db.queryForObject("SELECT coalesce(sum(amount),0) FROM coach_pilot.reservation WHERE pilot=?",Long.class,pilot);
    }

    @Test void ceilingAndRestart() throws Exception {
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->start(1_000_001));
        start(HOLD+110);
        UUID key=UUID.randomUUID();
        run().simulate(key,Fixture.SINGLE,fake);
        assertEquals(110,spent());
        assertThrows(IOException.class,()->run().simulate(key,Fixture.SINGLE,fake));
        assertThrows(IOException.class,()->run().simulate(key,Fixture.FULL,fake));
        run().simulate(UUID.randomUUID(),Fixture.SINGLE,fake);
        assertEquals(220,spent());
        assertFalse(new CoachPilotLedger(source).open(pilot));
        assertEquals(2,calls.get());
    }

    @Test void separateTransactionsCannotOverspend() throws Exception {
        start(HOLD);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var results=new ArrayList<Future<Boolean>>();
            for(int i=0;i<12;i++) results.add(pool.submit(()->{
                try {run().simulate(UUID.randomUUID(),Fixture.SINGLE,fake);return true;}
                catch(IOException refused){return false;}
            }));
            int ok=0;
            for(var result:results) if(result.get()) ok++;
            assertEquals(1,ok);
            assertEquals(1,calls.get());
            assertEquals(110,spent());
        }
    }

    @Test void unknownAndOrphanedHoldsBlockFurtherRequests() {
        start(1_000_000);
        assertThrows(IOException.class,()->run().simulate(UUID.randomUUID(),Fixture.SINGLE,b->new byte[0]));
        assertEquals(HOLD,spent());
        assertFalse(new CoachPilotLedger(source).open(pilot));
        UUID other=UUID.randomUUID();
        db.update("INSERT INTO coach_pilot.budget VALUES(?,1000000,now()+interval '1 hour',false)",other);
        assertTrue(new CoachPilotLedger(source).reserve(other,UUID.randomUUID(),Fixture.SHORT));
        assertFalse(new CoachPilotLedger(source).reserve(other,UUID.randomUUID(),Fixture.SINGLE));
        assertEquals(HOLD,spent());
    }

    @Test void emergencyStopsActiveAndFutureRuns() throws Exception {
        start(1_000_000);
        var entered=new CountDownLatch(1);
        var interrupted=new CountDownLatch(1);
        var active=run();
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var result=pool.submit(()->active.simulate(UUID.randomUUID(),Fixture.SINGLE,b->{
                entered.countDown();
                try {Thread.sleep(8000);} catch(InterruptedException e){interrupted.countDown();}
                return fake.generate(b);
            }));
            assertTrue(entered.await(3,TimeUnit.SECONDS));
            active.stop();
            assertTrue(interrupted.await(1,TimeUnit.SECONDS));
            assertThrows(ExecutionException.class,result::get);
            assertThrows(IOException.class,()->run().simulate(UUID.randomUUID(),Fixture.SINGLE,fake));
            assertEquals(HOLD,spent());
        }
    }

    @Test void disabledAndExpiredNeverDispatch() {
        db.update("INSERT INTO coach_pilot.budget(pilot,expires_at) VALUES(?,now()+interval '1 hour')",pilot);
        assertThrows(IOException.class,()->run().simulate(UUID.randomUUID(),Fixture.SINGLE,fake));
        db.update("UPDATE coach_pilot.budget SET stopped=false,ceiling=1000000,expires_at=now() WHERE pilot=?",pilot);
        assertThrows(IOException.class,()->run().simulate(UUID.randomUUID(),Fixture.SINGLE,fake));
        assertEquals(0,calls.get());
    }

    @Test void fixedHttpsDestinationAndNoCredentialInUrl() throws Exception {
        byte[] key="fake_synthetic_secret_12345".getBytes(StandardCharsets.US_ASCII);
        var req=CoachPilotHttps.request(Fixture.SINGLE,key);
        assertArrayEquals(new byte[key.length],key);
        assertEquals("https",req.uri().getScheme());
        assertEquals("generativelanguage.googleapis.com",req.uri().getHost());
        assertNull(req.uri().getQuery());
        assertEquals("POST",req.method());
        assertTrue(req.headers().firstValue("x-goog-api-key").isPresent());
        assertThrows(IOException.class,()->CoachPilotHttps.request(Fixture.SINGLE,new byte[30]));
        assertEquals(0,AUTHORIZED_MICRO_EUR);
        assertEquals("Real transport disabled",assertThrows(IOException.class,
            ()->CoachPilotHttps.send(Fixture.SINGLE)).getMessage());
    }
}
