package com.aneto.registo_horas_service.security;

import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import javax.net.ssl.*;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;
import static com.aneto.registo_horas_service.security.CoachPilot341IT.db;
import static com.aneto.registo_horas_service.security.CoachPilot341IT.source;

class CoachPilot343IT {
    @TempDir static Path tmp;
    static final String password=UUID.randomUUID().toString();
    static SSLContext trusted,valid,wrongHost,expired;
    final UUID pilot=UUID.randomUUID();
    final CoachPilotLedger ledger=new CoachPilotLedger(source);
    final CoachPilotRun runner=new CoachPilotRun(ledger,pilot);
    final AtomicInteger hits=new AtomicInteger();
    final AtomicReference<String> protocol=new AtomicReference<>();
    HttpsServer server;

    static void keytool(String store,String... args) throws Exception {
        var cmd=new ArrayList<>(List.of(Path.of(System.getProperty("java.home"),"bin","keytool").toString(),
            "-keystore",store+".p12","-storetype","PKCS12","-storepass:env","PILOT_TEST_PASS"));
        cmd.addAll(List.of(args));
        var pb=new ProcessBuilder(cmd).directory(tmp.toFile());
        pb.environment().put("PILOT_TEST_PASS",password);
        var proc=pb.redirectErrorStream(true).start();
        var output=proc.getInputStream().readAllBytes();
        assertEquals(0,proc.waitFor(),()->new String(output,StandardCharsets.UTF_8));
    }

    static SSLContext certificate(String name,String san,boolean past) throws Exception {
        keytool(name,"-genkeypair","-alias","server","-keyalg","EC","-dname","CN=fixture.invalid");
        keytool(name,"-certreq","-alias","server","-file","csr");
        keytool("ca","-gencert","-alias","ca","-infile","csr","-outfile","leaf","-ext","SAN="+san,
            "-ext","EKU=serverAuth","-startdate",past?"-3d":"-1d","-validity",past?"1":"3");
        keytool(name,"-importcert","-alias","ca","-file","root","-noprompt");
        keytool(name,"-importcert","-alias","server","-file","leaf","-noprompt");
        var km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        km.init(KeyStore.getInstance(tmp.resolve(name+".p12").toFile(),password.toCharArray()),password.toCharArray());
        var tls=SSLContext.getInstance("TLS");
        tls.init(km.getKeyManagers(),null,null);
        return tls;
    }

    @BeforeAll static void prepare() throws Exception {
        CoachPilot341IT.setup();
        db.execute(Files.readString(Path.of("dev/coach/pilot343.sql")));
        keytool("ca","-genkeypair","-alias","ca","-keyalg","EC","-dname","CN=Coach DEV test CA",
            "-ext","BC=ca:true","-startdate","-5d");
        keytool("ca","-exportcert","-alias","ca","-file","root");
        keytool("trust","-importcert","-alias","ca","-file","root","-noprompt");
        var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(KeyStore.getInstance(tmp.resolve("trust.p12").toFile(),password.toCharArray()));
        trusted=SSLContext.getInstance("TLS");
        trusted.init(null,tm.getTrustManagers(),null);
        valid=certificate("valid","ip:127.0.0.1",false);
        wrongHost=certificate("wrong","dns:fixture.invalid",false);
        expired=certificate("expired","ip:127.0.0.1",true);
    }

    @BeforeEach void provision(){
        db.update("INSERT INTO coach_pilot.budget VALUES(?,1000000,now()+interval '1 hour',false)",pilot);
    }
    @AfterEach void close(){if(server!=null)server.stop(0);}

    URI listen(SSLContext tls,String mode) throws IOException {
        server=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/",x->{
            try(x){
                hits.incrementAndGet();
                protocol.set(((HttpsExchange)x).getSSLSession().getProtocol());
                if(!"POST".equals(x.getRequestMethod()) || x.getRequestURI().getQuery()!=null ||
                    !"synthetic_dev_key_not_valid".equals(x.getRequestHeaders().getFirst("x-goog-api-key"))){
                    x.sendResponseHeaders(403,-1);return;
                }
                if(mode.equals("redirect")){
                    x.getResponseHeaders().set("Location","/other");
                    x.sendResponseHeaders(307,-1);return;
                }
                byte[] payload=x.getRequestBody().readNBytes(2001);
                for(var f:Fixture.values()) if(Arrays.equals(payload,encode(f))){
                    int in=mode.equals("max")?2000:150;
                    int out=mode.equals("max")?500:30;
                    var reply=("""
                        {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"%s"}]}}],
                         "usageMetadata":{"promptTokenCount":%d,"totalTokenCount":%d}}
                        """).formatted(CoachSimulation.indices(f.count),in,in+out).getBytes(StandardCharsets.UTF_8);
                    if(mode.equals("large")) reply=new byte[65537];
                    x.getResponseHeaders().set("Content-Type","application/json");
                    x.sendResponseHeaders(200,reply.length);
                    x.getResponseBody().write(reply);return;
                }
                x.sendResponseHeaders(400,-1);
            }
        });
        server.start();
        return URI.create("https://127.0.0.1:"+server.getAddress().getPort()+ENDPOINT.getPath());
    }

    CoachPilotHttps.MockExchange transport(HttpClient client,URI uri){
        return req->CoachPilotHttps.localExchange(client,HttpRequest.newBuilder(req,(k,v)->true).uri(uri).build());
    }
    int total(){
        return db.queryForObject("SELECT sum(amount) FROM coach_pilot.reservation WHERE pilot=?",Integer.class,pilot);
    }

    @Test void tenSyntheticRequestsOverVerifiedTls() throws Exception {
        try(var client=CoachPilotHttps.clientBuilder().sslContext(trusted).build()){
            var mock=transport(client,listen(valid,"normal"));
            for(var f:Fixture.values()){
                var result=runner.simulateHttps(UUID.randomUUID(),f,mock);
                assertEquals(CoachSimulation.indices(f.count),result.indices());
            }
            assertEquals(10,hits.get());
            assertEquals(1660,total());
            assertTrue(Set.of("TLSv1.2","TLSv1.3").contains(protocol.get()));
            System.out.println("Loopback: "+protocol.get()+", 10 synthetic requests, "+total()+" micro-EUR");
        }
    }

    @Test void exactEuroBoundaryThroughTls() throws Exception {
        db.update("""
            INSERT INTO coach_pilot.reservation(pilot,command,fixture,state,amount)
            SELECT ?,gen_random_uuid(),'FULL','DONE',2500 FROM generate_series(1,399)
            """,pilot);
        try(var client=CoachPilotHttps.clientBuilder().sslContext(trusted).build()){
            var mock=transport(client,listen(valid,"max"));
            runner.simulateHttps(UUID.randomUUID(),Fixture.FULL,mock);
            assertEquals(1_000_000,total());
            assertFalse(ledger.open(pilot));
            assertThrows(IOException.class,()->runner.simulateHttps(UUID.randomUUID(),Fixture.SINGLE,mock));
            assertEquals(1,hits.get());
        }
    }

    void rejected(SSLContext cert,SSLContext trust,String mode,int expected) throws Exception {
        try(var client=CoachPilotHttps.clientBuilder().sslContext(trust).build()){
            var mock=transport(client,listen(cert,mode));
            assertThrows(IOException.class,()->runner.simulateHttps(UUID.randomUUID(),Fixture.PAIR,mock));
            assertEquals(expected,hits.get());
            assertFalse(ledger.open(pilot));
            assertEquals(HOLD,total());
        }
    }
    @Test void invalidSan() throws Exception {rejected(wrongHost,trusted,"normal",0);}
    @Test void invalidDate() throws Exception {rejected(expired,trusted,"normal",0);}
    @Test void untrusted() throws Exception {rejected(valid,SSLContext.getDefault(),"normal",0);}
    @Test void noRedirect() throws Exception {rejected(valid,trusted,"redirect",1);}
    @Test void tooLarge() throws Exception {rejected(valid,trusted,"large",1);}

    @Test void rejectsOversizeSecretAndExternalDestination() throws Exception {
        var secret=new byte[258];
        Arrays.fill(secret,(byte)'a');
        assertThrows(IOException.class,()->CoachPilotHttps.request(Fixture.SINGLE,secret));
        assertArrayEquals(new byte[258],secret);
        try(var client=CoachPilotHttps.clientBuilder().build()){
            var request=HttpRequest.newBuilder(URI.create("https://fixture.invalid")).build();
            assertThrows(IOException.class,()->CoachPilotHttps.localExchange(client,request));
        }
    }
}
