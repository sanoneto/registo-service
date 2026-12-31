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
import static com.aneto.registo_horas_service.security.ComparisonFixture.*;

/** Explicit DEV-only pipe, never a service. Child has neither DB settings nor network dependencies. */
class Comparison3103IT {
    @Test @Timeout(25) void isolatedLanguagePipeline() throws Exception {
        ComparisonFixture.setup();
        var owner=UUID.randomUUID();
        var key=digest("COACH_SIM/"+owner);
        var premium=new CoachPremium(key);
        var sql=new JdbcTemplate(db);
        var clock=Clock.fixed(NOW,ZoneOffset.UTC);
        sql.update("insert into coach_local.adult values (?,?,?)",key,UUID.randomUUID(),NOW.plusSeconds(86400).atOffset(ZoneOffset.UTC));
        var privacy=new CoachPrivacy(db,clock,35);
        privacy.decide(key,true,privacy.status(key).notice(),"0");
        var service=new CoachHybrid310(db,clock,premium,NORMAL);
        var dir=Path.of(System.getenv("COACH_BRIDGE_DIR")).toRealPath();
        var data=Path.of(System.getenv("COACH_BRIDGE_FIXTURE")).toRealPath();
        assertEquals("coach391",dir.getFileName().toString());
        assertEquals("demo56.json",data.getFileName().toString());
        var builder=new ProcessBuilder("node","compare3103.cjs",data.toString()).directory(dir.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().keySet().removeIf(k->!java.util.Set.of("PATH","SYSTEMROOT","TEMP","TMP","PATHEXT","WINDIR").contains(k.toUpperCase(java.util.Locale.ROOT)));
        var process=builder.start();
        try(var in=process.inputReader(); var out=process.outputWriter()){

            int done=0;
            for(String line; !(line=in.readLine()).equals("OK"); ){
                var expected=Hint.valueOf(line);
                var choice=service.route(owner,new Turn(owner,UUID.randomUUID(),expected,false));
                if(choice!=Choice.LOCAL) done++;
                out.write(choice.name()+"\n");
                out.flush();
            }
            assertTrue(process.waitFor(5,TimeUnit.SECONDS));
            assertEquals(0,process.exitValue());
            assertEquals(done,sql.queryForObject("select count(*) from coach_sim.requests where state='DONE'",Integer.class));
        } finally {process.destroyForcibly();}
    }
}
