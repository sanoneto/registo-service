package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CoachPrivacyTest {
    final OffsetDateTime now=OffsetDateTime.parse("2026-12-29T12:00Z");
    final String key=digest("COACH_SIM/A"), other=digest("COACH_SIM/B");
    final CoachPremium premium=new CoachPremium(key+","+other);
    final Clock clock=Clock.fixed(now.toInstant(),ZoneOffset.UTC);
    final DriverManagerDataSource source=new DriverManagerDataSource(
        "jdbc:h2:mem:"+UUID.randomUUID()+";MODE=PostgreSQL");
    final JdbcTemplate db=new JdbcTemplate(source);
    final CoachPrivacy privacy=new CoachPrivacy(source,clock,premium,35);

    Connection schema;
    @AfterEach void close() throws SQLException { schema.close(); }
    @BeforeEach void setup() throws Exception {
        String sql=Files.readString(Path.of("dev/coach/setup.sql")).replace("timestamptz","timestamp with time zone");
        schema=source.getConnection();
        try (var stmt=schema.createStatement()) {
            for (String command:sql.split(";")) if (!command.isBlank()) stmt.execute(command);
        }
    }
    void verifyAdult(String account) {
        db.update("INSERT INTO coach_sim.adult VALUES(?,?,?)",account,UUID.randomUUID(),now.plusDays(20));
    }
    void grant() {
        var before=privacy.status(key);
        assertTrue(privacy.decide(key,true,before.notice(),before.revision()).active());
    }
    @Test void noProofOrExpiredProofOrMissingEntitlement() {
        assertThrows(Conflict.class,()->privacy.decide(key,true,privacy.status(key).notice(),"0"));
        db.update("INSERT INTO coach_sim.adult VALUES(?,?,?)",key,UUID.randomUUID(),now);
        assertFalse(privacy.status(key).eligible());
        String free=digest("COACH_SIM/free");
        verifyAdult(free);
        assertFalse(privacy.status(free).eligible());
    }
    @Test void staleGrantAndWrongNoticeAreRejected() {
        verifyAdult(key);
        assertThrows(Conflict.class,()->privacy.decide(key,true,"old","0"));
        grant();
        var revoked=privacy.decide(key,false,null,null);
        assertNull(privacy.permit(key));
        assertThrows(Conflict.class,()->privacy.decide(key,true,revoked.notice(),"0"));
        assertEquals(revoked,privacy.decide(key,false,null,null));
        assertEquals(2,db.queryForObject("SELECT count(*) FROM coach_sim.privacy_event",Integer.class));
    }
    @Test void boundToAccountPolicyAndProof() {
        verifyAdult(key);
        verifyAdult(other);
        grant();
        assertNull(privacy.permit(other));
        assertNull(new CoachPrivacy(source,clock,premium,40).permit(key));
        db.update("UPDATE coach_sim.adult SET proof_id=? WHERE account_key=?",UUID.randomUUID(),key);
        assertNull(privacy.permit(key));
        assertFalse(privacy.decide(key,false,null,null).granted());
    }
    @Test void purgeOnlyExpiredRecordsIncludingUnsettledSyntheticHolds() {
        verifyAdult(key);
        grant();
        for (var date:List.of(now,now.plusDays(30)))
            db.update("INSERT INTO coach_sim.requests VALUES(?,?,?,?,?,?)",key,UUID.randomUUID(),key,date,1250,"HELD");
        var later=new CoachPrivacy(source,Clock.offset(clock,Duration.ofDays(35)),premium,35);
        assertNull(later.permit(key));
        later.purge();
        for (String table:List.of("adult","privacy_event"))
            assertEquals(0,db.queryForObject("SELECT count(*) FROM coach_sim."+table,Integer.class));
        assertEquals(1,db.queryForObject("SELECT count(*) FROM coach_sim.requests",Integer.class));
        assertThrows(IllegalArgumentException.class,()->new CoachPrivacy(source,clock,premium,2));
    }
    @Test void withdrawalDuringSimulationSuppressesResultAndReplay() {
        verifyAdult(key);
        grant();
        // H2 has no PostgreSQL advisory lock. Only stub the two PG lock statements.
        var ledger=new DelegatingDataSource(source) {
            @Override public Connection getConnection() throws SQLException {
                var real=super.getConnection();
                var proxy=mock(Connection.class,org.mockito.AdditionalAnswers.delegatesTo(real));
                doReturn(mock(Statement.class)).when(proxy).createStatement();
                return proxy;
            }
        };
        var calls=new AtomicInteger();
        var engine=new CoachSimulation(ledger,clock,new Limits(5000000,112500,5,now.plusDays(1).toInstant(),5000),
            (intent,count)->{
                calls.incrementAndGet();
                privacy.decide(key,false,null,null);
                return SIMULATED.select(intent,count);
            },premium,privacy::permit);
        var req=new Request(UUID.randomUUID(),Intent.SUMMARY,0);
        var id=UUID.randomUUID();
        var view=new View("A","1",List.of("synthetic"));
        for(int i=0;i<2;i++) assertEquals(new Result("LOCAL",view.facts()),engine.query(id,req,()->view));
        assertEquals(1,calls.get());
        assertNull(privacy.permit(key));
    }
    @Test void clientCannotAssertAgeOrChooseAccount() {
        var fixture=new CoachDevControllerTest();
        fixture.setup();
        for(String body:List.of("{\"action\":\"GRANT\",\"adult\":true}","{\"action\":\"REVOKE\",\"account\":\"B\"}",
                "{\"action\":\"STATUS\",\"action\":\"REVOKE\"}")) {
            var e=assertThrows(ResponseStatusException.class,()->fixture.api.privacy("dev",body.getBytes()));
            assertEquals(400,e.getStatusCode().value());
        }
    }
}
