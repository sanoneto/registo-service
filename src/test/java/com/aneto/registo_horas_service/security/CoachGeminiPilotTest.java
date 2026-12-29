package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

class CoachGeminiPilotTest {
    private static byte[] reply(String indices,int total) {
        return ("""
            {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"%s"}]}}],
             "usageMetadata":{"promptTokenCount":100,"totalTokenCount":%d}}
            """).formatted(indices,total).getBytes(StandardCharsets.UTF_8);
    }

    @Test void onlyFixedSyntheticFixturesAndNoAuthorizedSpend() throws Exception {
        assertEquals(0,AUTHORIZED_MICRO_EUR);
        assertEquals(1_000_000,PROPOSED_MICRO_EUR);
        assertThrows(IllegalArgumentException.class,()->new CoachGeminiPilot(b->null,PROPOSED_MICRO_EUR+1));
        for(var f:Fixture.values()) {
            var pilot=new CoachGeminiPilot(bytes->{
                assertTrue(new String(bytes,StandardCharsets.UTF_8).contains("Count: "+f.count));
                return reply(CoachSimulation.indices(f.count).toString(),120);
            },HOLD);
            assertEquals(CoachSimulation.indices(f.count),pilot.simulate(f).indices());
            assertEquals(HOLD-110,pilot.remainingSimulation());
        }
    }

    @Test void noRetryOrRefundOnInvalidDataOrUnknownCost() {
        for(Simulator fake:java.util.List.<Simulator>of(b->reply("[1]",120),b->reply("[0]",601),
                b->reply("[0]",100),b->new byte[65537],b->{throw new IOException();})) {
            var pilot=new CoachGeminiPilot(fake,HOLD);
            assertThrows(IOException.class,()->pilot.simulate(Fixture.SINGLE));
            assertEquals(0,pilot.remainingSimulation());
            assertThrows(IllegalStateException.class,()->pilot.simulate(Fixture.SINGLE));
        }
    }

    @Test void concurrentPilotCannotSpendBeyondOneHold() throws Exception {
        var calls=new AtomicInteger();
        var pilot=new CoachGeminiPilot(b->{calls.incrementAndGet();return reply("[0]",120);},HOLD);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks=new java.util.ArrayList<Future<Boolean>>();
            for(int i=0;i<20;i++) tasks.add(pool.submit(()->{
                try {pilot.simulate(Fixture.SINGLE);return true;}
                catch(IllegalStateException exhausted){return false;}
            }));
            int successes=0;
            for(var task:tasks) if(task.get()) successes++;
            assertEquals(1,successes);
            assertEquals(1,calls.get());
        }
    }
}
