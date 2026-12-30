package com.aneto.registo_horas_service.security;

import java.sql.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.Fixture;

final class CoachFreeLedgerCheck {
    public static void main(String[] args) throws Exception {
        String url=System.getenv("COACH_TEST_DB");
        if(!url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test")) throw new AssertionError();
        try(var db=DriverManager.getConnection(url,"dev",System.getenv("COACH_TEST_PASSWORD"));
            var s=db.createStatement()){
            CoachFreeOnly.prepare(db);
            for(var f:Fixture.values()){
                CoachFreeOnly.reserve(db,f);
                for(var denied:Fixture.values()){
                    try{CoachFreeOnly.reserve(db,denied);throw new AssertionError();}
                    catch(SQLException expected){if(!"Blocked".equals(expected.getMessage())) throw expected;}
                }
                if(s.executeUpdate("UPDATE free_only.attempt SET accepted=true WHERE NOT accepted AND cost_eur=0")!=1)
                    throw new AssertionError();
            }
            CoachFreeOnly.prepare(db);
            try{CoachFreeOnly.reserve(db,Fixture.SINGLE);throw new AssertionError();}
            catch(SQLException expected){if(!"Blocked".equals(expected.getMessage())) throw expected;}
            System.out.println("Free ledger OK");
        }
    }
}
