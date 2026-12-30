package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.net.http.HttpResponse;
import java.sql.*;
import java.time.Instant;
import java.util.Arrays;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

/** Standalone DEV command, deliberately outside the application classpath. */
final class CoachFreeOnly {
    record Check(String mode, String billing, long verified, String fingerprint) {
        void requireFree(byte[] key) throws IOException {
            long age=Instant.now().getEpochSecond()-verified;
            if(!"FREE_ONLY".equals(mode) || !"UNLINKED".equals(billing) ||
                    AUTHORIZED_MICRO_EUR!=0 || age<0 || age>180 || key.length<20 || key.length>256)
                throw new IOException("Free check unavailable");
            try {
                var digest=java.security.MessageDigest.getInstance("SHA-256").digest(key);
                if(!java.security.MessageDigest.isEqual(digest,java.util.HexFormat.of().parseHex(fingerprint)))
                    throw new IOException("Credential mismatch");
            } catch(java.security.NoSuchAlgorithmException e){throw new IOException();}
        }
    }

    static void reserve(Connection db, Fixture fixture) throws SQLException {
        reserve(db,fixture,false);
    }

    static void reserve(Connection db, Fixture fixture, boolean resume) throws SQLException {
        if(!db.getAutoCommit()) throw new SQLException("Durable commit required");
        if(resume && fixture==Fixture.SINGLE) throw new SQLException("Blocked");
        try(var stmt=db.prepareStatement("""
            INSERT INTO free_only.attempt(slot,fixture)
            SELECT ?,? WHERE NOT EXISTS (SELECT FROM free_only.attempt WHERE NOT accepted
                AND NOT (? AND slot=1 AND fixture='SINGLE'))
              AND (SELECT count(*) FROM free_only.attempt)=?
              AND (NOT ? OR EXISTS (SELECT FROM free_only.attempt
                  WHERE slot=1 AND fixture='SINGLE' AND NOT accepted AND cost_eur=0))
            ON CONFLICT DO NOTHING
            """)){
            stmt.setInt(1,fixture.ordinal()+1);
            stmt.setString(2,fixture.name());
            stmt.setBoolean(3,resume);
            stmt.setInt(4,fixture.ordinal());
            stmt.setBoolean(5,resume);
            if(stmt.executeUpdate()!=1) throw new SQLException("Blocked");
        }
    }

    static void prepare(Connection db) throws SQLException {
        try(var stmt=db.createStatement()){
            stmt.execute("SET synchronous_commit=on");
            stmt.execute("CREATE SCHEMA IF NOT EXISTS free_only");
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS free_only.attempt(
                    slot integer PRIMARY KEY CHECK(slot BETWEEN 1 AND 10),
                    fixture text NOT NULL UNIQUE,
                    started timestamptz NOT NULL DEFAULT clock_timestamp(),
                    cost_eur integer NOT NULL DEFAULT 0 CHECK(cost_eur=0),
                    accepted boolean NOT NULL DEFAULT false,
                    ms bigint, input_tokens integer, output_tokens integer, thoughts integer)
                """);
        }
    }

    static void requireOriginal(Connection db) throws SQLException {
        try(var stmt=db.createStatement()){
            stmt.execute("SET synchronous_commit=on");
            try(var result=stmt.executeQuery("""
                SELECT count(*)=1 AND bool_and(slot=1 AND fixture='SINGLE'
                    AND NOT accepted AND cost_eur=0 AND ms IS NULL AND input_tokens IS NULL
                    AND output_tokens IS NULL AND thoughts IS NULL) FROM free_only.attempt
                """)){
                if(!result.next() || !result.getBoolean(1)) throw new SQLException("Blocked");
            }
        }
    }

    static String category(Throwable error){
        for(Throwable cause=error;cause!=null;cause=cause.getCause()){
            if(cause instanceof java.net.UnknownHostException ||
               cause instanceof java.nio.channels.UnresolvedAddressException) return "DNS";
            if(cause instanceof javax.net.ssl.SSLException ||
               cause instanceof java.security.cert.CertificateException) return "TLS";
            if(cause instanceof java.net.http.HttpTimeoutException ||
               cause instanceof java.net.SocketTimeoutException) return "TIMEOUT";
        }
        if(error instanceof SQLException) return "DATABASE";
        if(error instanceof InterruptedException) return "INTERRUPTED";
        if(error instanceof java.net.ConnectException) return "CONNECT";
        return "IO";
    }

    static final ObjectMapper JSON=new ObjectMapper()
        .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    static com.fasterxml.jackson.databind.JsonNode validate(Fixture fixture,byte[] body) throws IOException {
        if(body.length>65536) throw new IOException();
        var root=JSON.readTree(body);
        var part=root.at("/candidates/0/content/parts/0");
        // A signature is opaque metadata. Never store it or relax the text-only contract.
        if(part instanceof com.fasterxml.jackson.databind.node.ObjectNode object &&
                object.path("thoughtSignature").isTextual() && !object.path("thoughtSignature").asText().isBlank())
            object.remove("thoughtSignature");
        decode(fixture,JSON.writeValueAsBytes(root));
        return root.path("usageMetadata");
    }

    static String stage="PREFLIGHT";
    static void checkHeaders(int status,String type) throws IOException {
        stage="HTTP_"+status;
        if(status!=200) throw new IOException();
        stage="CONTENT_TYPE";
        if(!type.split(";",2)[0].trim().equalsIgnoreCase("application/json")) throw new IOException();
    }
    static void reserveConversation(Connection db, CoachConversation.Scenario scenario) throws SQLException {
        if(!db.getAutoCommit() || scenario.slot()<8 || scenario.slot()>10) throw new SQLException("Blocked");
        var names=new java.util.ArrayList<>(java.util.List.of("SINGLE","PAIR","SHORT","LEGS","REPEATS"));
        for(var prior:CoachConversation.Scenario.values()){
            if(prior==scenario) break;
            names.add(prior.name());
        }
        try(var stmt=db.prepareStatement("""
            INSERT INTO free_only.attempt(slot,fixture)
            SELECT ?,? FROM free_only.attempt
            HAVING array_agg(fixture ORDER BY slot)=? AND max(slot)=?
               AND bool_and(cost_eur=0 AND accepted=(slot NOT IN (1,5,7)))
            ON CONFLICT DO NOTHING
            """)){
            stmt.setInt(1,scenario.slot());
            stmt.setString(2,scenario.name());
            stmt.setArray(3,db.createArrayOf("text",names.toArray()));
            stmt.setInt(4,scenario.slot()-1);
            if(stmt.executeUpdate()!=1) throw new SQLException("Blocked");
        }
    }

    static void run(Connection db, Check check, byte[] key) throws Exception {
        check.requireFree(key);
        try(var config=db.createStatement()){config.execute("SET synchronous_commit=on");}
        try(var client=CoachPilotHttps.clientBuilder().build()){
            for(var scenario:java.util.List.of(CoachConversation.Scenario.FALTAS,
                    CoachConversation.Scenario.ADESAO,CoachConversation.Scenario.JOELHO)){
                stage="PREFLIGHT";
                var payload=CoachConversation.encode(scenario);
                var request=CoachPilotHttps.signedRequest(key.clone(),()->payload);
                check.requireFree(key);
                reserveConversation(db,scenario);
                check.requireFree(key);
                stage="SEND";
                long start=System.nanoTime();
                var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
                byte[] body;
                try(var stream=response.body()){
                    checkHeaders(response.statusCode(),response.headers().firstValue("Content-Type").orElse(""));
                    stage="BODY";
                    body=stream.readNBytes(65537);
                }
                long ms=(System.nanoTime()-start)/1_000_000;
                stage="VALIDATION";
                CoachConversation.Draft draft;
                try { draft=CoachConversation.decode(scenario,body); }
                catch(CoachConversation.Rejected rejected){
                    stage="VALIDATION_"+rejected.reason.name();
                    throw rejected;
                }
                catch(com.fasterxml.jackson.core.JsonProcessingException e){stage="INVALID_JSON";throw e;}
                var usage=draft.usage();
                stage="USAGE";
                int input=usage.path("promptTokenCount").intValue();
                int output=usage.path("totalTokenCount").intValue()-input;
                if(usage.has("thoughtsTokenCount") && !usage.path("thoughtsTokenCount").isInt()) throw new IOException();
                int thoughts=usage.path("thoughtsTokenCount").asInt(0);
                if(thoughts<0 || thoughts>output) throw new IOException();
                try(var done=db.prepareStatement("""
                    UPDATE free_only.attempt SET accepted=true,ms=?,input_tokens=?,output_tokens=?,thoughts=?
                    WHERE slot=? AND NOT accepted
                    """)){
                    done.setLong(1,ms);
                    done.setInt(2,input);
                    done.setInt(3,output);
                    done.setInt(4,thoughts);
                    done.setInt(5,scenario.slot());
                    if(done.executeUpdate()!=1) throw new SQLException();
                }
                System.out.printf("%s REVIEW_PENDING length=%s ms=%d in=%d out=%d thoughts=%d%n",
                    scenario,draft.preferredLength()?"TARGET":"REVIEW",ms,input,output,thoughts);
                System.out.write(("Rascunho DEV para revisão humana: "+draft.text()+"\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
    }

    private static final boolean PILOT_01_CLOSED=true;

    public static void main(String[] args) {
        if(PILOT_01_CLOSED){
            System.err.println("Pilot 01 closed: 10/10");
            System.exit(1);
        }
        byte[] key=null;
        int status=1;
        try {
            if(args.length!=6 || !"CONVERSATION_35".equals(args[5]) ||
                    !args[4].matches("[0-9]{4,5}")) throw new IOException();
            var check=new Check(args[0],args[1],Long.parseLong(args[2]),args[3]);
            key=System.in.readNBytes(257);
            check.requireFree(key);
            try(var db=DriverManager.getConnection("jdbc:postgresql://127.0.0.1:"+args[4]+"/coach_free",
                    "coach",System.getenv("COACH_FREE_DB_PASSWORD"))){
                run(db,check,key);
                status=0;
            }
        } catch(Exception failure){
            System.err.println("FREE_ONLY stopped stage="+stage+" category="+category(failure));
        } finally {if(key!=null) Arrays.fill(key,(byte)0);}
        System.exit(status);
    }
}
