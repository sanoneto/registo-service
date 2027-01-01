package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.Files;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class Personality3107Test {
    @ParameterizedTest @ValueSource(ints={41,42,43,44,45,56,57,59,60})
    void sealedPrompt(int id)throws Exception{
        var trial=new Trial3104(null);
        var mapper=new ObjectMapper();
        var body=mapper.readTree(trial.preview3107(id));
        var fixture=mapper.readTree(Files.readAllBytes(Trial3104.ROOT.resolve("cases.json")));
        var item=fixture.get(8+Personality3107.PENDING.indexOf(id));
        assertEquals(id,item.get("id").asInt());
        String prompt=body.at("/contents/0/parts/0/text").asText();
        assertTrue(prompt.endsWith("Contexto: "+item.get("context").asText()+"\nPedido: "+item.get("question").asText()));
        for(String required:List.of("Português europeu","trata por tu","profissional","motivador","80 palavras",
                "Não alteres prescrições","sintomas","Sem números ou emojis",
                Set.of(42,43,44,45,60).contains(id)?"rascunho":"passo mensurável"))
            assertTrue(prompt.contains(required));
        assertTrue(prompt.getBytes(UTF_8).length<=600);
        assertEquals(300,body.at("/generationConfig/maxOutputTokens").asInt());
        assertEquals(1,body.at("/generationConfig/candidateCount").asInt());
    }
    @Test void exactPending()throws Exception{
        var trial=new Trial3104(null);
        var previous=List.of(1,5,21,22,23,24,35,40);
        assertEquals(Personality3107.PENDING,trial.remaining(previous));
        for(int id:previous)assertThrows(IllegalArgumentException.class,()->trial.preview3107(id));
    }
    @Test void localOnly(){
        var metric=new Personality3107.Attendance(4,4);
        assertEquals("Treinos concluídos: 4 de 4 (100%). 💪",metric.line());
        assertTrue(new Personality3107.Attendance(4,7).line().endsWith("(57,1%)."));
        assertThrows(IllegalArgumentException.class,()->new Personality3107.Attendance(1,0));
        var blocked=new Trial3104.Review("local",Optional.empty(),Trial3104.Code.CLINICAL);
        assertEquals("local",Personality3107.forReview(blocked,metric));
        var accepted=new Trial3104.Review("local",Optional.of("Que hábito te ajudou?"),Trial3104.Code.QUARANTINE);
        assertEquals("Que hábito te ajudou?",Personality3107.forReview(accepted,null));
        assertEquals(metric.line()+"\nQue hábito te ajudou?",Personality3107.forReview(accepted,metric));
    }
}
