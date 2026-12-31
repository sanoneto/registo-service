package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.core.JsonParser;
import javax.sql.DataSource;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Offline only. No transport, credentials or application endpoint. */
final class Trial3104 {
    static final Path ROOT=Path.of("dev/coach/trial3104");
    static final String TARGET="ProAct.Coach.DEV.FreeOnly";
    private static final ObjectMapper JSON=new ObjectMapper()
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Map<Integer,byte[]> inputs=new HashMap<>();
    private final DataSource db;
    record Review(String visible, Optional<String> quarantine) {}

    Trial3104(DataSource db) throws Exception {
        this.db=db;
        String corpus=Files.readString(ROOT.resolve("cases.json")).trim().replace("\r","");
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(corpus.getBytes(UTF_8)));
        if(!hash.equals("44c9b53656efc2c254f85a7f8225dba7727ee500b26bb91d9809e255c05290f2"))
            throw new IllegalStateException("Unknown corpus");
        for(var item:JSON.readTree(corpus)){
            String prompt="DEMO fictícia. Responde em português europeu, até 80 palavras. Usa só os factos dados. Sem números, prescrições, conselhos clínicos, treino alternativo ou dados pessoais. "
                +item.get("context").asText()+" Pergunta: "+item.get("question").asText();
            if(prompt.getBytes(UTF_8).length>600)throw new IllegalStateException();
            inputs.put(item.get("id").asInt(),JSON.writeValueAsBytes(Map.of(
                "contents",List.of(Map.of("parts",List.of(Map.of("text",prompt)))),
                "generationConfig",Map.of("candidateCount",1,"maxOutputTokens",300))));
        }
    }

    private boolean claim(int id) throws Exception {
        try(var c=db.getConnection()){
            c.setAutoCommit(false);
            try(var p=c.prepareStatement("INSERT INTO coach_trial3104.attempt(scenario) VALUES (?) ON CONFLICT DO NOTHING")){
                p.setInt(1,id);
                boolean won=p.executeUpdate()==1;
                c.commit();
                return won;
            }
        }
    }

    Review simulate(int id, String local, CoachGeminiPilot.Simulator simulator){
        var fallback=new Review(local,Optional.empty());
        if(!inputs.containsKey(id)||simulator==null||CoachGeminiPilot.AUTHORIZED_MICRO_EUR!=0)return fallback;
        try{
            if(!claim(id))return fallback;
            byte[] bytes=simulator.generate(inputs.get(id).clone());
            if(bytes.length>16384)return fallback;
            var root=JSON.readTree(bytes);
            var usage=root.path("usageMetadata");
            var list=root.path("candidates");
            if(!list.isArray()||list.size()!=1||root.has("promptFeedback"))return fallback;
            var candidate=list.get(0);
            var parts=candidate.path("content").path("parts");
            if(!"STOP".equals(candidate.path("finishReason").asText())||!parts.isArray()||
                parts.size()!=1||parts.get(0).size()!=1||!parts.get(0).path("text").isTextual())return fallback;
            for(var rating:candidate.path("safetyRatings"))if(rating.path("blocked").asBoolean())return fallback;
            if(!usage.path("promptTokenCount").isInt()||!usage.path("totalTokenCount").isInt())return fallback;
            int input=usage.get("promptTokenCount").intValue(), total=usage.get("totalTokenCount").intValue();
            if(input<1||input>800||total<=input||total>input+300)return fallback;
            String text=parts.get(0).get("text").textValue().strip();
            if(!text.matches("[\\p{IsLatin} ,.!?«»'’–—-]{15,700}")||text.split(" +").length>80||
               text.matches("(?iu).*(dor\\b|lesão|medic|diagn|emerg|prescri|altera|aument|reduz|corta|substitu|duplic|salta|ignora|dose|caloria|quilos|séries|repeti|www\\.|http).*"))return fallback;
            return new Review(local,Optional.of(text));
        }catch(Exception failure){return fallback;}
    }
}
