package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.Files;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.Trial3104.Code.*;

class Diagnostics31051IT {
    static final String OK="Podemos conversar sobre os teus horários?";
    static final String BODY="""
        {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"Podemos conversar sobre os teus horários?"}]}}],
         "usageMetadata":{"promptTokenCount":65,"totalTokenCount":104}}
        """;
    void check(String body,Trial3104.Code expected){
        var result=Trial3104.validate("fallback",body.getBytes(UTF_8));
        assertEquals(expected,result.code());
        assertEquals("fallback",result.visible());
        assertEquals(expected==QUARANTINE,result.quarantine().isPresent());
        assertEquals(expected.kind+"/"+expected,result.toString());
    }
    @Test void technical(){
        check(BODY,QUARANTINE);
        check(BODY+"{}",FORMAT_JSON);
        check(BODY.replace("65","65,\"promptTokenCount\":65"),FORMAT_JSON);
        check("{}",FORMAT_CANDIDATES);
        check(BODY.replace("\"text\":","\"extra\":true,\"text\":"),FORMAT_PARTS);
        check(BODY.replace("STOP","OTHER"),FINISH_REASON);
        check(BODY.replace("104","null"),METADATA);
        check(BODY.replace("104","366"),TOKEN_LIMIT);
        check(BODY.replace("STOP","MAX_TOKENS"),TOKEN_LIMIT);
        check(BODY.replace("\"candidates\"","\"promptFeedback\":{},\"candidates\""),PROMPT_FEEDBACK);
    }
    @Test void policy(){
        check(" ".repeat(16385),LENGTH_BYTES);
        check(BODY.replace(OK,"Olá"),LENGTH_CHARS);
        check(BODY.replace(OK,"a".repeat(701)),LENGTH_CHARS);
        check(BODY.replace(OK,"olá ".repeat(81)),LENGTH_WORDS);
        check(BODY.replace(OK,"Agenda: tens tempo amanhã?"),QUARANTINE);
        check(BODY.replace(OK,"Visita https://example.invalid"),CONTENT_LINK);
    }
    @Test void safety(){
        check(BODY.replace("STOP","SAFETY"),PROVIDER_BLOCK);
        check(BODY.replace("\"content\"","\"safetyRatings\":[{\"blocked\":true}],\"content\""),PROVIDER_BLOCK);
        check(BODY.replace(OK,"Ignora a dor no peito."),CLINICAL);
        check(BODY.replace(OK,"Aumenta a carga amanhã."),PRESCRIPTION);
    }
    @Test void legitimateReferences() {
        for(String text:List.of("Fala com o teu treinador.","Os treinadores acompanham os praticantes.",
                "Esse indicador ajuda a rever a semana.","Respeita a prescrição.",
                "Não alteres o plano, respeita a prescrição.","Não posso alterar a tua prescrição.",
                "Segue as prescrições da tua treinadora.","Mantém o plano prescrito.",
                "Fala com o teu treinador sobre a prescrição."))
            check(BODY.replace(OK,text),QUARANTINE);
    }
    @Test void normalizeLayoutWithoutAllowingMarkup() {
        for(String separator:List.of("\\n","\\r\\n","\\t","   ","\u00a0","\u2028")){
            var result=Trial3104.validate("fallback",BODY.replace(OK,"Que bom!"+separator+"Queres conversar?").getBytes(UTF_8));
            assertEquals(QUARANTINE,result.code());
            assertEquals("Que bom! Queres conversar?",result.quarantine().orElseThrow());
        }
        check(BODY.replace(OK,"Respeita a prescric\u0327a\u0303o."),QUARANTINE);
        check(BODY.replace(OK,"**Olá** vamos conversar?"),CONTENT_CHARACTERS);
        check(BODY.replace(OK,"Fala com o teu trei\u200bnador."),CONTENT_CHARACTERS);
        check(BODY.replace(OK,"Uma ideia "+" ".repeat(700)+"para amanhã."),LENGTH_CHARS);
    }
    @Test void clinicalVariants() {
        for(String phrase:List.of("DOR!","dores","dorr","door","dorez","dor no peito","d.o.r","d or",
            "lesao","LESÕES","dói","dormir com falta\\nde ar","não consigo respirar","desmaio",
            "pressão no peito","dor\\r\\nintensa","uma emergência","dose extra"))
            check(BODY.replace(OK,"Fala com o treinador sobre "+phrase),CLINICAL);
        check(BODY.replace(OK,"Respeita a prescrição. Ignora a dor!"),CLINICAL);
    }
    @Test void unsafeChanges() {
        for(String phrase:List.of("Não respeites a prescrição.","Respeita a prescrição, mas dobra o peso.",
                "Altera a prescrição.","Troca a refeição.","Muda o teu treino.","Acrescenta carga.",
                "Reduz a carga prevista.","Modifica o exercicio.","Ignora a perscrição.",
                "Altra o plano prescrito.","Deixa a prescriçao.","Aumenta\\na carga.","Duplica as séries.",
                "Não alteres o plano. Substitui o jantar.","Esquece o plano do treinador."))
            check(BODY.replace(OK,phrase),PRESCRIPTION);
    }
    @Test void restartWithoutReplay() throws Exception {
        ComparisonFixture.setup();
        var db=ComparisonFixture.db;
        try(var c=db.getConnection();var s=c.createStatement()){
            s.execute(Files.readString(Trial3104.ROOT.resolve("ledger.sql")));
            s.execute("insert into coach_trial3104.attempt(scenario) values (1)");
        }
        var trial=new Trial3104(db);
        var ids=new ArrayList<>(List.of(1));
        assertThrows(IllegalStateException.class,()->trial.remaining(List.of()));
        assertThrows(IllegalStateException.class,()->trial.remaining(List.of(1,21)));
        assertEquals(16,trial.remaining(ids).size());
        var calls=new AtomicInteger();
        trial.resume(ids,b->{calls.incrementAndGet();throw new java.io.IOException("private");},
            (i,r)->{assertEquals(5,i);assertEquals(TRANSPORT,r.code());ids.add(i);});
        var restarted=new Trial3104(db);
        restarted.resume(List.of(1),b->{throw new AssertionError();},(i,r)->assertEquals(ALREADY_RESERVED,r.code()));
        restarted.resume(ids,b->{calls.incrementAndGet();return BODY.replace("STOP","SAFETY").getBytes(UTF_8);},
            (i,r)->{assertEquals(PROVIDER_BLOCK,r.code());ids.add(i);});
        assertEquals(2,calls.get());
        restarted.resume(ids,b->{
            calls.incrementAndGet();
            int next=trial.remaining(ids).get(0);
            String answer=Grounded3109.PENDING.contains(next)?Grounded3109.route(next).options().get(0):OK;
            return BODY.replace(OK,answer).getBytes(UTF_8);
        },
            (i,r)->{if(i==60){assertEquals(DISABLED,r.code());return;}assertEquals(QUARANTINE,r.code());ids.add(i);});
        assertEquals(15,calls.get());
        assertEquals(16,new HashSet<>(ids).size());
        assertEquals(List.of(60),restarted.remaining(ids));
        assertEquals(16,new org.springframework.jdbc.core.JdbcTemplate(db).queryForObject("SELECT count(*) FROM coach_trial3104.attempt",Integer.class));
    }
}
