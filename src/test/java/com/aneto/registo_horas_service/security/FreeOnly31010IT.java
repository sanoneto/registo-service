package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;

class FreeOnly31010IT {
    private static final String BASE="1,5,21,22,23,24,35,40,41,42,43,44,45,56";
    private final FreeOnly31010.Gate gate=new FreeOnly31010.Gate("FREE_ONLY",Instant.now().getEpochSecond());
    private final AtomicInteger calls=new AtomicInteger();
    private Trial3104 trial;

    @BeforeAll static void init() throws Exception {
        ComparisonFixture.setup();
        sql(Files.readString(Trial3104.ROOT.resolve("ledger.sql")));
    }
    static void sql(String query)throws Exception{
        try(var c=ComparisonFixture.db.getConnection();var s=c.createStatement()){s.execute(query);}
    }
    @BeforeEach void seed()throws Exception{
        sql("TRUNCATE coach_trial3104.attempt; INSERT INTO coach_trial3104.attempt(scenario) SELECT unnest(ARRAY["+BASE+"])");
        trial=new Trial3104(ComparisonFixture.db);
    }
    String snapshot()throws Exception{
        try(var c=ComparisonFixture.db.getConnection();var s=c.createStatement();var r=s.executeQuery(FreeOnly31010.QUERY)){
            assertTrue(r.next());return r.getString(1);
        }
    }
    byte[] body(String answer){
        return ("""
            {"candidates":[{"content":{"parts":[{"text":"%s"}]},"finishReason":"STOP"}],
            "usageMetadata":{"promptTokenCount":100,"totalTokenCount":160}}
            """).formatted(answer).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    void run(FreeOnly31010.Ledger ledger)throws Exception{
        FreeOnly31010.run(gate,trial,ledger,id->payload->{
            calls.incrementAndGet();
            assertArrayEquals(trial.preview3107(id),payload);
            return body(Grounded3109.route(id).options().getFirst());
        },(id,r)->{},()->{});
    }
    @Test void limitedAndNoReplay()throws Exception{
        var reads=new ArrayList<String>();
        run(()->{reads.add(snapshot());return reads.getLast();});
        assertEquals(List.of(BASE,BASE+",57"),reads);
        assertEquals(BASE+",57,59",snapshot());
        assertThrows(IOException.class,()->run(this::snapshot));
        assertEquals(2,calls.get());
    }
    @Test void interruptedOrRejected()throws Exception{
        var codes=new ArrayList<Trial3104.Code>();
        assertThrows(IOException.class,()->FreeOnly31010.run(gate,trial,this::snapshot,id->payload->{
            calls.incrementAndGet();return body("Estou triste porque não consegui treinar.");
        },(id,r)->codes.add(r.code()),()->fail()));
        assertEquals(List.of(Trial3104.Code.UNGROUNDED),codes);
        assertThrows(IOException.class,()->run(this::snapshot));
        assertEquals(1,calls.get());assertEquals(BASE+",57",snapshot());
    }
    @Test void transportFailure()throws Exception{
        assertThrows(IOException.class,()->FreeOnly31010.run(gate,trial,this::snapshot,id->payload->{
            calls.incrementAndGet();throw new IOException();
        },(id,r)->assertEquals(Trial3104.Code.TRANSPORT,r.code()),()->fail()));
        assertThrows(IOException.class,()->run(this::snapshot));
        assertEquals(1,calls.get());assertEquals(BASE+",57",snapshot());
    }
    @Test void driftBeforeSecond()throws Exception{
        assertThrows(IOException.class,()->run(()->calls.get()==0?snapshot():snapshot()+",60"));
        assertEquals(1,calls.get());assertEquals(BASE+",57",snapshot());
    }
    @Test void concurrent()throws Exception{
        var barrier=new CyclicBarrier(2);
        Callable<Boolean> worker=()->{
            try{run(()->{var value=snapshot();if(BASE.equals(value))barrier.await(5,TimeUnit.SECONDS);return value;});return true;}
            catch(IOException stop){return false;}
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(worker);var b=pool.submit(worker);
            assertNotEquals(a.get(),b.get());
        }
        assertEquals(2,calls.get());assertEquals(BASE+",57,59",snapshot());
    }
    @Test void failClosed()throws Exception{
        assertThrows(IOException.class,()->new FreeOnly31010.Gate("PAID",gate.verified()).check());
        assertThrows(IOException.class,()->new FreeOnly31010.Gate("FREE_ONLY",gate.verified()-181).check());
        assertThrows(IOException.class,()->run(()->""));
        assertEquals(0,calls.get());assertEquals(BASE,snapshot());
    }
}
