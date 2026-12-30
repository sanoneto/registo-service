package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.sql.*;
import java.util.concurrent.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;
import static com.aneto.registo_horas_service.security.CoachFreeOnly.*;

final class CoachRecoveryCheck {
    static void require(boolean value){if(!value) throw new AssertionError();}
    static Connection open() throws SQLException {
        String url=System.getenv("COACH_TEST_DB");
        require(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test"));
        return DriverManager.getConnection(url,"dev",System.getenv("COACH_TEST_PASSWORD"));
    }
    static void blocked(Connection db) throws SQLException {
        try{requireOriginal(db);throw new AssertionError();}
        catch(SQLException expected){require("Blocked".equals(expected.getMessage()));}
    }
    public static void main(String[] args) throws Exception {
        require(category(new IOException("secret",new java.net.UnknownHostException())).equals("DNS"));
        require(category(new javax.net.ssl.SSLHandshakeException("secret")).equals("TLS"));
        require(category(new java.net.http.HttpTimeoutException("secret")).equals("TIMEOUT"));
        String sample="""
            {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"[0]","thoughtSignature":"mock"}]}}],
             "usageMetadata":{"promptTokenCount":50,"totalTokenCount":56}}
            """;
        try{decode(Fixture.SINGLE,sample.getBytes());throw new AssertionError();}
        catch(IOException expected){require("Invalid candidate or usage".equals(expected.getMessage()));}
        require(validate(Fixture.SINGLE,sample.getBytes()).path("totalTokenCount").asInt()==56);
        for(String bad:new String[]{sample.replace("thoughtSignature","functionCall"),sample.replace("[0]","[3]"),
                sample.replace("mock",""),sample.replace("56","500")}){
            try{validate(Fixture.SINGLE,bad.getBytes());throw new AssertionError();}
            catch(IOException expected){}
        }
        try(var db=open();var s=db.createStatement()){
            prepare(db);
            blocked(db);
            reserve(db,Fixture.SINGLE);
            requireOriginal(db);
            try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
                var start=new CyclicBarrier(2);
                Callable<Integer> race=()->{
                    try(var other=open()){
                        requireOriginal(other);
                        start.await(5,TimeUnit.SECONDS);
                        try{reserve(other,Fixture.PAIR,true);return 1;}
                        catch(SQLException e){require("Blocked".equals(e.getMessage()));return 0;}
                    }
                };
                var a=pool.submit(race);
                var b=pool.submit(race);
                require(a.get()+b.get()==1);
            }
            blocked(db);
            try{reserve(db,Fixture.SHORT,true);throw new AssertionError();}
            catch(SQLException expected){require("Blocked".equals(expected.getMessage()));}
            for(var f:Fixture.values()){
                if(f==Fixture.SINGLE) continue;
                if(f!=Fixture.PAIR) reserve(db,f,true);
                require(s.executeUpdate("UPDATE free_only.attempt SET accepted=true WHERE slot>1 AND NOT accepted")==1);
            }
            blocked(db);
            try(var r=s.executeQuery("""
                SELECT count(*),count(DISTINCT fixture),count(*) FILTER(WHERE accepted),
                  count(*) FILTER(WHERE slot=1 AND fixture='SINGLE' AND NOT accepted AND ms IS NULL)
                FROM free_only.attempt
                """)){
                require(r.next() && r.getInt(1)==10 && r.getInt(2)==10 && r.getInt(3)==9 && r.getInt(4)==1);
            }
            System.out.println("Recovery OK: SINGLE unchanged, 9 distinct new slots, replay denied");
        }
    }
}
