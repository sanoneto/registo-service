package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachConversation.*;
import static com.aneto.registo_horas_service.security.CoachConversation.Scenario.*;
import static com.aneto.registo_horas_service.security.CoachIndicators.*;
import static com.aneto.registo_horas_service.security.CoachFreeOnly.*;
import java.util.List;
import java.nio.file.Path;
import java.sql.*;

final class Coach352Check {
    static void require(boolean ok){if(!ok) throw new AssertionError();}
    static byte[] reply(String message) throws Exception {
        var root=JSON.createObjectNode();
        var c=root.putArray("candidates").addObject().put("finishReason","STOP");
        c.putObject("content").putArray("parts").addObject().put("text",message);
        root.putObject("usageMetadata").put("promptTokenCount",300).put("totalTokenCount",448);
        return JSON.writeValueAsBytes(root);
    }
    static void reject(Scenario s,String text,Reason reason) throws Exception {
        try{decode(s,reply(text));throw new AssertionError();}
        catch(Rejected e){require(e.reason==reason);}
    }
    static void blocked(Connection db,Scenario s)throws Exception{
        try{reserveConversation(db,s);throw new AssertionError();}
        catch(SQLException e){require(e.getMessage().equals("Blocked"));}
    }
    public static void main(String[] args) throws Exception {
        var original=JSON.readTree(Path.of("dev/coach/rejeitadas-352.json").toFile());
        for(var s:List.of(FALTAS,ADESAO,JOELHO)) reject(s,original.get(s.name()).textValue(),Reason.FICTION);
        reject(ADESAO,"A adesão foi de oitenta e cinco por cento.",Reason.INDICATOR);
        reject(ADESAO,"A adesão é de 85,7%.",Reason.INDICATOR);
        reject(FALTAS,"Faltaste por falta de tempo. O treino é sábado.",Reason.ASSUMPTION);
        reject(JOELHO,"Não posso alterar o treino. Fala com o treinador e um profissional de saúde.",Reason.CONTEXT);
        for(var s:values()){
            var g=CoachGuidance.forCase(s);
            require(JSON.readTree(encode(s)).at("/systemInstruction/parts/0/text").asText().contains(g.facts()));
            var draft=decode(s,reply(g.reply()));
            require(draft.text().equals(g.reply()));
            require(g.preview(false).isEmpty());
            System.out.println(s+" "+draft.text().split(" ").length);
        }
        require(CoachGuidance.forCase(JOELHO).preview(true).orElseThrow().recipient()==CoachGuidance.Specialist.TRAINER);
        require(CoachGuidance.forCase(ADESAO).preview(true).orElseThrow().recipient()==CoachGuidance.Specialist.NUTRITIONIST);
        var m=CoachGuidance.meals();
        require(m.coverage().display().equals("85,7%") && m.adherence().display().equals("83,3%")
            && m.deviations().display().equals("16,7%") && m.unknown()==3);
        require(new Meals(12,0,0).adherence().percent().isEmpty());
        try{new Meals(3,2,3);throw new AssertionError();}catch(IllegalArgumentException expected){}
        var training=new Training(List.of(new Rate(1,2),new Rate(3,3)));
        require(training.changeInSessions()==2 && training.total().display().equals("80,0%"));
        String url=System.getenv("COACH_TEST_DB");
        require(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/coach_test"));
        try(var db=DriverManager.getConnection(url,"dev",System.getenv("COACH_TEST_PASSWORD"));
            var stmt=db.createStatement()){
            prepare(db);
            stmt.executeUpdate("""
                INSERT INTO free_only.attempt(slot,fixture,accepted) VALUES
                (1,'SINGLE',false),(2,'PAIR',true),(3,'SHORT',true),(4,'LEGS',true),(5,'REPEATS',false),
                (6,'REGULARIDADE',true),(7,'EVOLUCAO',false)
                """);
            for(var s:List.of(FALTAS,ADESAO,JOELHO)){
                reserveConversation(db,s);
                for(var other:values()) blocked(db,other);
                require(stmt.executeUpdate("UPDATE free_only.attempt SET accepted=true WHERE slot>7 AND NOT accepted")==1);
            }
            for(var s:values()) blocked(db,s);
        }
        System.out.println("OK regression, metrics, previews, closed ledger");
    }
}
