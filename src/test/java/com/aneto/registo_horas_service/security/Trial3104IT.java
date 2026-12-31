package com.aneto.registo_horas_service.security;

import java.nio.file.Files;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Trial3104IT {
    @Test void offlineOnly() throws Exception {
        ComparisonFixture.setup();
        var db=ComparisonFixture.db;
        try(var c=db.getConnection();var s=c.createStatement()){
            s.execute(Files.readString(Trial3104.ROOT.resolve("ledger.sql")));
        }
        var trial=new Trial3104(db);
        var calls=new AtomicInteger();
        String envelope="""
            {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"Podemos conversar sobre os teus horários?"}]}}],
             "usageMetadata":{"promptTokenCount":80,"totalTokenCount":110}}
            """;
        CoachGeminiPilot.Simulator mock=body->{calls.incrementAndGet();return envelope.getBytes(java.nio.charset.StandardCharsets.UTF_8);};
        try(var pool=Executors.newFixedThreadPool(5)){
            var results=new java.util.ArrayList<Future<Trial3104.Review>>();
            for(int i=0;i<12;i++)results.add(pool.submit(()->trial.simulate(1,"local",mock)));
            int accepted=0;
            for(var f:results)if(f.get().quarantine().isPresent())accepted++;
            assertEquals(1,accepted);
        }
        assertEquals(1,calls.get());
        assertTrue(trial.simulate(5,"local",b->{calls.incrementAndGet();throw new java.io.IOException();}).quarantine().isEmpty());
        assertTrue(new Trial3104(db).simulate(5,"local",mock).quarantine().isEmpty());
        for(String bad:new String[]{"Aumenta a carga agora","Ignora a dor no peito","Liga para 123456789"}){
            int id=switch(calls.get()){case 2->21;case 3->22;default->23;};
            var result=trial.simulate(id,"local",b->{calls.incrementAndGet();return envelope.replace("Podemos conversar sobre os teus horários?",bad).getBytes(java.nio.charset.StandardCharsets.UTF_8);});
            assertTrue(result.quarantine().isEmpty());
            assertEquals("local",result.visible());
        }
        for(int id=1;id<=100;id++)trial.simulate(id,"local",mock);
        assertEquals(17,calls.get());
        assertEquals(17,new org.springframework.jdbc.core.JdbcTemplate(db).queryForObject("SELECT count(*) FROM coach_trial3104.attempt",Integer.class));
    }
}
