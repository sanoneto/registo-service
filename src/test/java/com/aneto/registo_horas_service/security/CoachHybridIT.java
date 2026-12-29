package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;
import static com.aneto.registo_horas_service.security.CoachSimulationIT.*;

class CoachHybridIT {
    final CoachSimulationIT fixture=new CoachSimulationIT();
    final Request summary=new Request(REQ.planId(),Intent.SUMMARY,0);
    final String account=digest("COACH_SIM/A");
    final CoachPremium premium=new CoachPremium(account+","+digest("COACH_SIM/B"));
    final AtomicInteger calls=new AtomicInteger();
    final Provider counted=(i,n)->{calls.incrementAndGet();return SIMULATED.select(i,n);};
    final Limits limits=new Limits(5000000,112500,5,NORMAL.expiry(),2000);

    @BeforeAll static void start() throws Exception { CoachSimulationIT.setup(); }
    @BeforeEach void clear() throws Exception { fixture.reset(); }
    CoachSimulation service(Limits cap,Provider sim) {
        return new CoachSimulation(db,Clock.fixed(NOW,ZoneOffset.UTC),cap,sim,premium,key -> "test-consent");
    }
    String ask(CoachSimulation service,View view) {
        return service.query(UUID.randomUUID(),summary,()->view).mode();
    }

    @Test void simpleAndFreeNeverReserve() throws Exception {
        var engine=service(limits,counted);
        for(var intent:List.of(Intent.TODAY,Intent.EXERCISES,Intent.PENDING,Intent.MEALS))
            assertEquals("LOCAL",engine.query(UUID.randomUUID(),new Request(REQ.planId(),intent,0),()->A).mode());
        assertEquals("LOCAL",ask(engine,new View("free","1",A.facts())));
        assertEquals("LOCAL",ask(service(new Limits(0,112500,5,NORMAL.expiry(),2000),counted),A));
        assertEquals(0,calls.get());
        assertEquals(0,fixture.total());
    }

    @Test void replayIsAccountScopedAndReauthorised() throws Exception {
        var e=service(limits,counted);
        var key=UUID.randomUUID();
        var first=e.query(key,summary,()->A);
        assertEquals("SIMULATED",first.mode());
        assertEquals(first,e.query(key,summary,()->A));
        assertEquals(1,calls.get());
        assertEquals(30,fixture.total());
        assertThrows(Conflict.class,()->e.query(key,summary,()->new View("A","2",A.facts())));
        assertThrows(SecurityException.class,()->e.query(key,summary,()->{throw new SecurityException();}));
        assertNotEquals(first.facts(),e.query(key,summary,()->B).facts());
        assertEquals(2,calls.get());
    }

    @Test void concurrentHoldsBlockDuplicatesAndGlobalOverspend() throws Exception {
        var entered=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var cap=new Limits(1250,112500,5,NORMAL.expiry(),5000);
        var slow=service(cap,(i,n)->{
            entered.countDown();
            try {release.await();} catch(InterruptedException ex){throw new IllegalStateException(ex);}
            return counted.select(i,n);
        });
        var other=service(cap,counted);
        var key=UUID.randomUUID();
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var task=pool.submit(()->slow.query(key,summary,()->A));
            try {
                assertTrue(entered.await(3,TimeUnit.SECONDS));
                assertEquals(1250,fixture.total());
                assertEquals("LOCAL",other.query(key,summary,()->A).mode());
                assertEquals("LOCAL",ask(other,A));
                assertEquals("LOCAL",ask(other,B));
            } finally {release.countDown();}
            assertEquals("SIMULATED",task.get().mode());
            assertEquals(1,calls.get());
        }
    }

    @Test void dailyAndMonthlyIndependentOfOtherAccounts() throws Exception {
        var e=service(limits,counted);
        for(int i=0;i<5;i++) assertEquals("SIMULATED",ask(e,A));
        assertEquals("LOCAL",ask(e,A));
        try(var c=db.getConnection();var p=c.prepareStatement("""
            INSERT INTO coach_sim.requests
            SELECT ?,gen_random_uuid(),?,?::timestamptz - ((n+4)/5)*interval '1 day',30,'DONE'
            FROM generate_series(1,85) n
            """)) {
            p.setString(1,account);
            p.setString(2,digest("history"));
            p.setObject(3,NOW.atOffset(ZoneOffset.UTC));
            assertEquals(85,p.executeUpdate());
        }
        var tomorrow=new CoachSimulation(db,Clock.fixed(NOW.plusSeconds(86400),ZoneOffset.UTC),limits,counted,premium,key -> "test-consent");
        assertEquals("LOCAL",ask(tomorrow,A));
        assertEquals("SIMULATED",ask(tomorrow,B));
        assertEquals(6,calls.get());
    }

    @Test void tokenCapsAndUnknownCostsAreConservative() throws Exception {
        assertEquals(1250,CoachPremium.MAX_COST);
        assertEquals(2000,premium.input(Intent.SUMMARY,account,List.of("x".repeat(1935))));
        assertEquals("LOCAL",ask(service(limits,counted),new View("A","1",List.of("á".repeat(1000)))));
        assertEquals(0,calls.get());
        assertEquals("LOCAL",ask(service(limits,(i,n)->new Selection(i,indices(n),501)),A));
        assertEquals("LOCAL",ask(service(limits,(i,n)->{throw new IllegalStateException();}),A));
        assertEquals(2500,fixture.total());
    }

    @Test void summaryRequiresApprovedOwnedPlan() {
        var api=new CoachDevControllerTest();
        api.setup();
        org.mockito.Mockito.when(api.plan.getNomeAluno()).thenReturn("another");
        assertEquals(403,assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->api.ask("SUMMARY")).getStatusCode().value());
        org.mockito.Mockito.verifyNoInteractions(api.nutrition,api.db,api.sessions);
    }
}
