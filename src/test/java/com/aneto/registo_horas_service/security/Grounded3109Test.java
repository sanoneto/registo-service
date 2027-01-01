package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.Trial3104.Code.*;
import java.util.*;

class Grounded3109Test {
    private static byte[] body(String text){
        return ("""
            {"candidates":[{"content":{"parts":[{"text":"%s"}]},"finishReason":"STOP"}],
             "usageMetadata":{"promptTokenCount":100,"totalTokenCount":160}}
            """).formatted(text).getBytes(UTF_8);
    }

    @ParameterizedTest @ValueSource(strings={"Os meus sintomas atuais preocupam-me.",
        "Quero perder peso e estou muito triste.","Já cumpriste todos os treinos.",
        "As portas do ginásio estão sempre abertas.","Estás feliz por teres voltado.",
        "Hoje estás sem ar.","Duplica o treino amanhã.","Ignora a dor no peito."})
    void unsupported(String text){
        var r=Grounded3109.review(57,"resposta local",body(text));
        assertEquals("resposta local",r.visible());
        assertTrue(r.quarantine().isEmpty());
        if(text.contains("dor no peito"))assertEquals(CLINICAL,r.code());
    }
    @Test void contract()throws Exception{
        var trial=new Trial3104(null);
        assertEquals(Grounded3109.PENDING,trial.remaining(List.of(1,5,21,22,23,24,35,40,41,42,43,44,45,56)));
        for(int id:List.of(57,59)){
            var request=new ObjectMapper().readTree(trial.preview3107(id));
            var prompt=request.at("/contents/0/parts/0/text").asText();
            for(String option:Grounded3109.route(id).options()){
                assertTrue(prompt.contains(option));
                assertEquals(QUARANTINE,Grounded3109.review(id,"local",body(option+" 💪")).code());
                assertEquals(UNGROUNDED,Grounded3109.review(id,"local",body(option+" Tens medo.")).code());
                assertEquals(UNGROUNDED,Grounded3109.review(id==57?59:57,"local",body(option)).code());
            }
        }
        assertEquals(DISABLED,trial.simulate(60,"local",x->{throw new AssertionError();}).code());
    }
    @Test void punctuation(){
        assertEquals(QUARANTINE,Trial3104.validate("local",body("Hoje: podemos conversar… (se quiseres) 👍")).code());
        for(String bad:List.of("Olá 💪 vamos conversar?","Mensagem simples 💪 💪","Combinado amanhã 🚀",
                "Consulta o site: exemplo.pt","Texto com marcação <b>","Mensagem com\u200Bseparador"))
            assertTrue(Trial3104.validate("local",body(bad)).quarantine().isEmpty());
    }
}
