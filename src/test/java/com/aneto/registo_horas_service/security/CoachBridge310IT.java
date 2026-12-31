package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.UUID;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachHybrid310.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;
import static com.aneto.registo_horas_service.security.CoachSimulationIT.*;

/** Explicit DEV-only pipe, never a service. Child has neither DB settings nor network dependencies. */
class CoachBridge310IT {
    @Test @Timeout(25) void isolatedLanguagePipeline() throws Exception {
        CoachSimulationIT.setup();
        var owner=UUID.randomUUID();
        var key=digest("COACH_SIM/"+owner);
        var premium=new CoachPremium(key);
        var sql=new JdbcTemplate(db);
        var clock=Clock.fixed(NOW,ZoneOffset.UTC);
        sql.update("insert into coach_sim.adult values (?,?,?)",key,UUID.randomUUID(),NOW.plusSeconds(86400).atOffset(ZoneOffset.UTC));
        var privacy=new CoachPrivacy(db,clock,premium,35);
        privacy.decide(key,true,privacy.status(key).notice(),"0");
        var service=new CoachHybrid310(db,clock,premium,NORMAL);
        var dir=Path.of(System.getenv("COACH_BRIDGE_DIR")).toRealPath();
        var data=Path.of(System.getenv("COACH_BRIDGE_FIXTURE")).toRealPath();
        assertEquals("coach391",dir.getFileName().toString());
        assertEquals("demo56.json",data.getFileName().toString());
        var builder=new ProcessBuilder("node","hybrid310.cjs",data.toString()).directory(dir.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().keySet().removeIf(k->!java.util.Set.of("PATH","SYSTEMROOT","TEMP","TMP","PATHEXT","WINDIR").contains(k.toUpperCase(java.util.Locale.ROOT)));
        var process=builder.start();
        try(var in=process.inputReader(); var out=process.outputWriter()){
            for(var expected:java.util.List.of(Hint.ROUTINE_BARRIER,Hint.LOW_CONFIDENCE,Hint.MESSAGE_HELP)){
                assertEquals(expected.name(),in.readLine());
                var choice=service.route(owner,new Turn(owner,UUID.randomUUID(),expected,false));
                assertNotEquals(Choice.LOCAL,choice);
                out.write(choice.name()+"\n");
                out.flush();
            }
            assertEquals("OK",in.readLine());
            assertTrue(process.waitFor(5,TimeUnit.SECONDS));
            assertEquals(0,process.exitValue());
            assertEquals(3,sql.queryForObject("select count(*) from coach_sim.requests where state='DONE'",Integer.class));
        } finally {process.destroyForcibly();}
    }
}
