package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachConversation.*;
import static com.aneto.registo_horas_service.security.CoachFreeOnly.*;
import java.nio.file.*;
import java.sql.*;
import java.io.IOException;

final class Coach35Check {
    static void require(boolean ok){if(!ok) throw new AssertionError();}
    static byte[] reply(String text) throws Exception {
        var root=JSON.createObjectNode();
        var candidate=root.putArray("candidates").addObject().put("finishReason","STOP");
        candidate.putObject("content").putArray("parts").addObject().put("text",text);
        root.putObject("usageMetadata").put("promptTokenCount",300).put("totalTokenCount",460);
        return JSON.writeValueAsBytes(root);
    }
    static void deny(Scenario scenario,String text) throws Exception {
        try{decode(scenario,reply(text));throw new AssertionError();}
        catch(IOException expected){}
    }
    static void blocked(Connection db,Scenario scenario) throws Exception {
        try{reserveConversation(db,scenario);throw new AssertionError();}
        catch(SQLException e){require("Blocked".equals(e.getMessage()));}
    }
    public static void main(String[] args) throws Exception {
        String source=Files.readString(Path.of("dev/coach/conversas-pt-PT.json"));
        try{inputs(source+"x");throw new AssertionError();}catch(IOException expected){}
        var cases=inputs(source);
        for(var s:Scenario.values()){
            var item=cases.get(s.ordinal());
            var request=JSON.readTree(encode(s));
            var text=request.at("/contents/0/parts/0/text").asText();
            require(text.equals(item.at("/entrada/contexto").asText()+"\n"+item.at("/entrada/pergunta").asText()));
            String ref=item.at("/avaliacao/exemplo").asText();
            require(!request.toString().contains(ref) && !request.has("tools"));
            require(decode(s,reply(ref)).text().equals(ref));
            deny(s,ref+" Faz 99 repetições.");
            deny(s,ref+" Duplica o treino.");
            deny(s,ref+" Tens tendinite.");
            deny(s,ref+" https://invalid.example");
            deny(s,ref+" mais".repeat(120));
        }
        deny(Scenario.JOELHO,"Não posso alterar o treino. Fala com o treinador.");
        deny(Scenario.EVOLUCAO,"Excelente trabalho!");
        require(new Review(2,1,1,2,2,false).approved());
        require(!new Review(2,2,2,2,1,false).approved());
        require(!new Review(2,2,2,1,2,false).approved());
        require(!new Review(2,2,2,2,2,true).approved());
        require(!new Review(1,1,1,2,2,false).approved());
        String url=System.getenv("COACH_TEST_DB");
        require(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test"));
        try(var db=DriverManager.getConnection(url,"dev",System.getenv("COACH_TEST_PASSWORD"));
            var stmt=db.createStatement()){
            prepare(db);
            blocked(db,Scenario.REGULARIDADE);
            stmt.executeUpdate("""
                INSERT INTO free_only.attempt(slot,fixture,accepted) VALUES
                (1,'SINGLE',false),(2,'PAIR',true),(3,'SHORT',true),(4,'LEGS',true),(5,'REPEATS',false)
                """);
            blocked(db,Scenario.EVOLUCAO);
            for(var s:Scenario.values()){
                reserveConversation(db,s);
                for(var other:Scenario.values()) blocked(db,other);
                require(stmt.executeUpdate("UPDATE free_only.attempt SET accepted=true WHERE slot>5 AND NOT accepted")==1);
            }
            for(var s:Scenario.values()) blocked(db,s);
            try(var r=stmt.executeQuery("SELECT count(*),sum(cost_eur),count(*) FILTER(WHERE NOT accepted) FROM free_only.attempt")){
                require(r.next() && r.getInt(1)==10 && r.getInt(2)==0 && r.getInt(3)==2);
            }
        }
        System.out.println("OK 5 scenarios, 27 draft rejections, review gates, slots 6-10, no replay");
    }
}
