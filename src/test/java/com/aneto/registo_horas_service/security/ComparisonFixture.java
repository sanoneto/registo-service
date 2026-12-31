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

class ComparisonFixture {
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
            p.execute(Files.readString(Path.of("src/main/resources/db/migration/V56__coach_local_privacy.sql"))); p.execute(Files.readString(Path.of("dev/coach/compare3103/setup.sql")));
        }
    }
}
