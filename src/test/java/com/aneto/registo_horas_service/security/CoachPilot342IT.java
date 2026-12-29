package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;
import static com.aneto.registo_horas_service.security.CoachPilot341IT.*;

class CoachPilot342IT {
    final UUID id=UUID.randomUUID();
    final UUID command=UUID.randomUUID();
    final CoachPilotLedger ledger=new CoachPilotLedger(source);
    final CoachPilotRun runner=new CoachPilotRun(ledger,id);
    final AtomicInteger calls=new AtomicInteger();
    final CoachPilotHttps.MockExchange exchange=request->{
        calls.incrementAndGet();
        assertEquals(ENDPOINT,request.uri());
        assertEquals("POST",request.method());
        assertTrue(ledger.held(id,command,Fixture.SINGLE));
        assertEquals("synthetic_dev_key_not_valid",request.headers().firstValue("x-goog-api-key").orElseThrow());
        return new CoachPilot341IT().fake.generate(new byte[0]);
    };

    @BeforeAll static void prepare() throws Exception {CoachPilot341IT.setup();}
    @BeforeEach void fundSimulation(){
        db.update("INSERT INTO coach_pilot.budget VALUES(?,?,now()+interval '1 hour',false)",id,HOLD);
    }

    @Test void fundedSimulationCannotAuthorizeRealTransport() {
        assertThrows(IOException.class,()->runner.gemini(command,Fixture.SINGLE));
        assertFalse(ledger.reserve(id,command,Fixture.SINGLE,AUTHORIZED_MICRO_EUR));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM coach_pilot.reservation WHERE pilot=?",Integer.class,id));
    }

    @Test void settledExchangeAndAutomaticCutoff() throws Exception {
        runner.simulateHttps(command,Fixture.SINGLE,exchange);
        assertEquals(110,db.queryForObject("SELECT amount FROM coach_pilot.reservation WHERE pilot=? AND state='DONE'",Integer.class,id));
        assertThrows(IOException.class,()->runner.simulateHttps(UUID.randomUUID(),Fixture.SHORT,exchange));
        assertFalse(ledger.open(id));
        assertEquals(1,calls.get());
    }

    @Test void concurrentReplayAndSecondCommandAreDeniedBeforeTransport() throws Exception {
        var started=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var other=new CoachPilotRun(new CoachPilotLedger(source),id);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var result=pool.submit(()->runner.simulateHttps(command,Fixture.SINGLE,req->{
                started.countDown();
                try {release.await();} catch(InterruptedException e){throw new IOException();}
                return exchange.reply(req);
            }));
            try {
                assertTrue(started.await(3,TimeUnit.SECONDS));
                assertThrows(IOException.class,()->other.simulateHttps(command,Fixture.SINGLE,exchange));
                assertThrows(IOException.class,()->other.simulateHttps(UUID.randomUUID(),Fixture.SHORT,exchange));
            } finally {release.countDown();}
            result.get();
            assertEquals(1,calls.get());
        }
    }

    @Test void failureKeepsHoldAndDoesNotRetry() {
        assertThrows(IOException.class,()->runner.simulateHttps(command,Fixture.SINGLE,r->{
            calls.incrementAndGet();throw new IOException("synthetic fault");
        }));
        assertEquals(1,calls.get());
        assertEquals(HOLD,db.queryForObject("SELECT amount FROM coach_pilot.reservation WHERE pilot=? AND state='UNKNOWN'",Integer.class,id));
        assertFalse(ledger.open(id));
    }

    @Test void remoteStopCancelsMockExchange() throws Exception {
        var entered=new CountDownLatch(1);
        var interrupted=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var result=pool.submit(()->runner.simulateHttps(command,Fixture.SINGLE,r->{
                entered.countDown();
                try {Thread.sleep(8000);} catch(InterruptedException e){interrupted.countDown();}
                throw new IOException();
            }));
            assertTrue(entered.await(3,TimeUnit.SECONDS));
            new CoachPilotRun(new CoachPilotLedger(source),id).stop();
            assertTrue(interrupted.await(2,TimeUnit.SECONDS));
            assertThrows(ExecutionException.class,result::get);
            assertThrows(IOException.class,()->runner.simulateHttps(UUID.randomUUID(),Fixture.SINGLE,exchange));
            assertEquals(0,calls.get());
        }
    }
}
