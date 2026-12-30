package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

final class CoachConversationCheck {
    static final ObjectMapper json=new ObjectMapper();
    static void require(boolean ok){if(!ok) throw new AssertionError();}
    static byte[] reply(String selection) throws Exception {
        var root=json.createObjectNode();
        var c=root.putArray("candidates").addObject().put("finishReason","STOP");
        c.putObject("content").putArray("parts").addObject().put("text",selection);
        root.putObject("usageMetadata").put("promptTokenCount",100).put("totalTokenCount",112);
        return json.writeValueAsBytes(root);
    }

    public static void main(String[] args) throws Exception {
        for(var f:Fixture.values()){
            var body=encode(f);
            require(body.length<=768);
            var prompt=json.readTree(body).at("/contents/0/parts/0/text").asText();
            var pairs=json.readTree(prompt.split("Items: ",2)[1]);
            require(pairs.size()==f.count);
            for(int i=0;i<f.count;i++){
                require(pairs.get(i).get(0).asInt(-1)==i);
                require(pairs.get(i).get(1).asText().equals(f.occurrences.get(i).exercise()));
            }
        }
        var f=Fixture.REPEATS;
        var valid=decode(f,reply("[0,1,2,3,4]")).selection().indices();
        require(valid.stream().map(i->f.occurrences.get(i).exercise()).toList()
            .equals(List.of("Marcha","corrida","marcha","corrida","marcha")));
        for(String bad:List.of("[0,1]","[0,1,0,1,0]","[0,3,2,1,4]","[0,1,4,3,2]",
                "[0,1,2,3,4,4]","[0,1,2,3,5]","[0,1,2,3,4.0]","[0,1,2,3,4] true")){
            var response=reply(bad);
            try{decode(f,response);throw new AssertionError();}
            catch(IOException expected){}
        }
        var cases=json.readTree(Path.of("dev/coach/conversas-pt-PT.json").toFile());
        var ids=new HashSet<String>();
        require(cases.isArray() && cases.size()==5);
        for(var item:cases){
            require(ids.add(item.path("id").asText()));
            var input=item.path("entrada");
            require(input.size()==2 && input.path("pergunta").asText().endsWith("?")
                && !input.path("contexto").asText().isBlank());
            for(var key:List.of("criterio","exemplo","falha"))
                require(!item.path("avaliacao").path(key).asText().isBlank());
        }
        require(ids.equals(Set.of("regularidade","evolucao","faltas","adesao","joelho")));
        System.out.println("OK: 10 payloads, repeated identities, 8 invalid responses rejected, 5 offline scenarios");
    }
}
