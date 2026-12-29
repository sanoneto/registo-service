package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;

class CoachSimulationIT {
    static final Instant NOW=Instant.parse("2026-12-29T12:00:00Z");
    static final Request REQ=new Request(UUID.randomUUID(),Intent.MEALS,0);
    static final View A=new View("A","v1",List.of("Sopa"));
    static final View B=new View("B","v1",List.of("Pão"));
    static final Limits NORMAL=new Limits(5000000,200000,10,NOW.plusSeconds(864000),2000);
    static final DriverManagerDataSource db=new DriverManagerDataSource();
    AtomicInteger calls=new AtomicInteger();
    Provider counted=(i,n)->{ calls.incrementAndGet(); return SIMULATED.select(i,n); };

    @BeforeAll static void setup() throws Exception {
        String url=System.getenv("COACH_TEST_DB");
        assertNotNull(url);
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test"));
        db.setUrl(url);
        db.setUsername("dev");
        if (System.getenv("COACH_TEST_PASSWORD") != null) db.setPassword(System.getenv("COACH_TEST_PASSWORD"));
        try (var c=db.getConnection(); var p=c.createStatement()) {
            try (var r=p.executeQuery("SELECT to_regnamespace('coach_sim') IS NULL")) {
                assertTrue(r.next() && r.getBoolean(1),"Use a fresh disposable database");
            }
            p.execute(Files.readString(Path.of("dev/coach/setup.sql")));
        }
    }
    @BeforeEach void reset() throws Exception {
        try (var c=db.getConnection(); var p=c.createStatement()) {
            p.execute("TRUNCATE coach_sim.requests");
        }
    }
    int total() throws Exception {
        try (var c=db.getConnection(); var p=c.createStatement();
             var r=p.executeQuery("SELECT coalesce(sum(amount),0) FROM coach_sim.requests")) {
            r.next(); return r.getInt(1);
        }
    }
    CoachSimulation engine(Limits limits,Provider provider) {
        return new CoachSimulation(db,Clock.fixed(NOW,ZoneOffset.UTC),limits,provider);
    }
    @Test void disabledAndMissingData() throws Exception {
        for (var l: List.of(new Limits(0,200000,10,NORMAL.expiry(),2000),
                new Limits(5000000,200000,10,NOW,2000),new Limits(5000000,200000,10,null,2000))) {
            assertEquals("LOCAL",engine(l,counted).query(UUID.randomUUID(),REQ,()->A).mode());
        }
        assertTrue(engine(NORMAL,counted).query(UUID.randomUUID(),REQ,()->new View("A","v1",List.of())).facts().isEmpty());
        assertEquals(0,calls.get());
        assertEquals(0,total());
    }
    @Test void replayAndConflict() throws Exception {
        UUID id=UUID.randomUUID();
        for(int i=0;i<2;i++) assertEquals("SIMULATED",engine(NORMAL,counted).query(id,REQ,()->A).mode());
        assertThrows(Conflict.class,()->engine(NORMAL,counted).query(id,new Request(REQ.planId(),Intent.TODAY,0),()->A));
        assertEquals(1,calls.get());
        assertEquals(56,total());
        assertEquals(B.facts(),engine(NORMAL,counted).query(id,REQ,()->B).facts());
        assertEquals(112,total());
    }
    @Test void concurrentLastReservation() throws Exception {
        var gate=new CyclicBarrier(2);
        var e=engine(new Limits(2000,2000,10,NORMAL.expiry(),2000),counted);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var results=pool.invokeAll(List.<Callable<Result>>of(
                ()->{gate.await();return e.query(UUID.randomUUID(),REQ,()->A);},
                ()->{gate.await();return e.query(UUID.randomUUID(),REQ,()->B);}));
            assertEquals(Set.of("SIMULATED","LOCAL"),Set.of(results.getFirst().get().mode(),results.getLast().get().mode()));
        }
        assertEquals(1,calls.get());
        assertEquals(56,total());
    }
    @Test void inFlightAndConcurrentReplay() throws Exception {
        var start=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var id=UUID.randomUUID();
        var e=engine(NORMAL,(i,n)->{
            start.countDown();
            try {release.await();} catch(InterruptedException ex){throw new IllegalStateException(ex);}
            return counted.select(i,n);
        });
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var f=pool.submit(()->e.query(id,REQ,()->A));
            try {
                assertTrue(start.await(2,TimeUnit.SECONDS));
                assertEquals("LOCAL",e.query(id,REQ,()->A).mode());
                assertEquals("LOCAL",e.query(UUID.randomUUID(),REQ,()->A).mode());
                assertEquals(2000,total());
            } finally {release.countDown();}
            assertEquals("SIMULATED",f.get().mode());
        }
        assertEquals(1,calls.get());
    }
    @Test void revokedBeforeOrDuringRead() throws Exception {
        var e=engine(NORMAL,counted);
        assertThrows(SecurityException.class,()->e.query(UUID.randomUUID(),REQ,()->{throw new SecurityException();}));
        assertEquals(0,total());
        assertThrows(SecurityException.class,()->e.query(UUID.randomUUID(),REQ,()->{
            if(calls.get()>0) throw new SecurityException();
            return A;
        }));
        assertEquals(56,total());
        var reads=new AtomicInteger();
        assertThrows(Conflict.class,()->e.query(UUID.randomUUID(),REQ,()->reads.getAndIncrement()==0?A:B));
    }
    @Test void uncertainCostAndInvalidOutput() throws Exception {
        var id=UUID.randomUUID();
        var timeout=engine(new Limits(5000000,200000,10,NORMAL.expiry(),20),(i,n)->{
            try {Thread.sleep(500);} catch(InterruptedException ex){Thread.currentThread().interrupt();}
            return null;
        });
        assertEquals("LOCAL",timeout.query(id,REQ,()->A).mode());
        assertEquals("LOCAL",engine(NORMAL,counted).query(id,REQ,()->A).mode());
        assertEquals(0,calls.get());
        assertEquals(2000,total());
        assertEquals("LOCAL",engine(NORMAL,(i,n)->new Selection(i,List.of(99),8))
            .query(UUID.randomUUID(),REQ,()->A).mode());
        assertEquals(2056,total());
        assertEquals("LOCAL",engine(NORMAL,(i,n)->{throw new IllegalStateException();})
            .query(UUID.randomUUID(),REQ,()->A).mode());
        assertEquals(4056,total());
    }
    @Test void userQuotaAndCalendar() {
        var limits=new Limits(5000000,2000,1,NORMAL.expiry(),2000);
        engine(limits,counted).query(UUID.randomUUID(),REQ,()->A);
        assertEquals("LOCAL",engine(limits,counted).query(UUID.randomUUID(),REQ,()->A).mode());
        var tomorrow=new CoachSimulation(db,Clock.fixed(NOW.plusSeconds(86400),ZoneOffset.UTC),limits,counted);
        assertEquals("LOCAL",tomorrow.query(UUID.randomUUID(),REQ,()->A).mode());
        var january=new CoachSimulation(db,Clock.fixed(NOW.plusSeconds(3*86400),ZoneOffset.UTC),limits,counted);
        assertEquals("SIMULATED",january.query(UUID.randomUUID(),REQ,()->A).mode());
        assertEquals(2,calls.get());
    }
}
