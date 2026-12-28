package com.aneto.registo_horas_service.nutrition.diary;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.math.BigDecimal;
import java.time.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.*;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NutritionBillingBridgeTest {
    private final UUID owner=UUID.randomUUID(), key=UUID.randomUUID();
    private final AtomicReference<String> body=new AtomicReference<>();
    private final AtomicReference<String> path=new AtomicReference<>();
    private final AtomicInteger code=new AtomicInteger(200);
    private final UsageLedger usage=mock(UsageLedger.class);
    private final SimulatedBilling billing=new SimulatedBilling(mock(PlusAccounts.class),usage,
            mock(DiaryRequests.class),new BigDecimal("45"));
    private HttpServer server;
    private URI base;

    @BeforeEach void setup() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/v1/billing/",exchange->{
            try(exchange) {
                path.set(exchange.getRequestMethod()+" "+exchange.getRequestURI());
                if(!"Bearer synthetic".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        || exchange.getRequestBody().read()!=-1) {exchange.sendResponseHeaders(401,-1);return;}
                byte[] bytes=body.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(code.get(),bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        base=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/api/v1/billing/");
        var req=new MockHttpServletRequest();
        req.addHeader("Authorization","Bearer synthetic");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }
    @AfterEach void close() {
        RequestContextHolder.resetRequestAttributes();
        server.stop(0);
    }

    @Test void pilotDoesNotChangeLocalMeterOrCharge() {
        billing.connect(new NutritionBillingBridge(owner,false,base));
        body.set("""
            {"plan":"PLUS_PILOT","monthly":150,"daily":10,"priceCents":599,"chargedCents":0,"checkout":false,"paidAi":false}
            """);
        var status=billing.status(owner);
        assertEquals("GET /api/v1/billing/nutrition/pilot",path.get());
        assertEquals("Plus · Piloto gratuito",status.plan());
        assertEquals(BigDecimal.ZERO,status.chargedEur());
        path.set(null);
        billing.reserve(owner,key,LocalDate.now());
        verify(usage).save(any());
        assertNull(path.get());
        code.set(503);
        assertEquals("Plus DEV",billing.status(owner).plan());
        assertEquals(150,billing.status(owner).allowance());
    }

    @Test void sandboxUsesPersistentReservationsOnly() {
        billing.connect(new NutritionBillingBridge(owner,true,base));
        body.set("{\"remaining\":149,\"state\":\"ending\",\"expiresAt\":"+Instant.now().plusSeconds(600).getEpochSecond()+"}");
        assertEquals(1,billing.status(owner).used());
        body.set("\"RESERVED\"");
        billing.reserve(owner,key,LocalDate.now());
        assertEquals("POST /api/v1/billing/nutrition-test/mock-reservations/"+key,path.get());
        verify(usage,never()).save(any());
        body.set("\"DUPLICATE\"");
        assertDenied(409);
        body.set("\"DENIED\"");
        assertDenied(429);
        code.set(503);
        assertDenied(503);
        assertThrows(ResponseStatusException.class,()->billing.reserve(UUID.randomUUID(),key,LocalDate.now()));
    }
    private void assertDenied(int expected) {
        var e=assertThrows(ResponseStatusException.class,()->billing.reserve(owner,key,LocalDate.now()));
        assertEquals(expected,e.getStatusCode().value());
    }
}
