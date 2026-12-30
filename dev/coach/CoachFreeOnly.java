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
        if(!db.getAutoCommit()) throw new SQLException("Durable commit required");
        try(var stmt=db.prepareStatement("""
            INSERT INTO free_only.attempt(slot,fixture)
            SELECT ?,? WHERE NOT EXISTS (SELECT FROM free_only.attempt WHERE accepted=false)
              AND (SELECT count(*) FROM free_only.attempt)=?
            ON CONFLICT DO NOTHING
            """)){
            stmt.setInt(1,fixture.ordinal()+1);
            stmt.setString(2,fixture.name());
            stmt.setInt(3,fixture.ordinal());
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

    static void run(Connection db, Check check, byte[] key) throws Exception {
        check.requireFree(key);
        prepare(db);
        try(var client=CoachPilotHttps.clientBuilder().build()){
            for(var fixture:Fixture.values()){
                var request=CoachPilotHttps.request(fixture,key.clone());
                check.requireFree(key);
                reserve(db,fixture);
                check.requireFree(key);
                long start=System.nanoTime();
                var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
                byte[] body;
                try(var stream=response.body()){
                    if(response.statusCode()!=200 || !response.headers().firstValue("Content-Type")
                            .orElse("").split(";")[0].trim().equalsIgnoreCase("application/json")){
                        System.out.println("STOP HTTP "+response.statusCode());
                        throw new IOException();
                    }
                    body=stream.readNBytes(65537);
                }
                long ms=(System.nanoTime()-start)/1_000_000;
                decode(fixture,body);
                var usage=new ObjectMapper().readTree(body).path("usageMetadata");
                int input=usage.path("promptTokenCount").intValue();
                int output=usage.path("totalTokenCount").intValue()-input;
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
                    done.setInt(5,fixture.ordinal()+1);
                    if(done.executeUpdate()!=1) throw new SQLException();
                }
                System.out.printf("%s ok ms=%d in=%d out=%d thoughts=%d%n",fixture,ms,input,output,thoughts);
            }
        }
    }

    public static void main(String[] args) {
        byte[] key=null;
        int status=1;
        try {
            if(args.length!=5 || !args[4].matches("[0-9]{4,5}")) throw new IOException();
            var check=new Check(args[0],args[1],Long.parseLong(args[2]),args[3]);
            key=System.in.readNBytes(257);
            check.requireFree(key);
            try(var db=DriverManager.getConnection("jdbc:postgresql://127.0.0.1:"+args[4]+"/coach_free",
                    "coach",System.getenv("COACH_FREE_DB_PASSWORD"))){
                run(db,check,key);
                status=0;
            }
        } catch(Exception failure){
            System.err.println("FREE_ONLY stopped: "+failure.getClass().getSimpleName());
        } finally {if(key!=null) Arrays.fill(key,(byte)0);}
        System.exit(status);
    }
}
