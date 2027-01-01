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
    private final Map<Integer,byte[]> inputs=new LinkedHashMap<>();
    private final DataSource db;
    record Review(String visible, Optional<String> quarantine, Code code) { @Override public String toString(){return code.kind+"/"+code;} }

    Trial3104(DataSource db) throws Exception {
        this.db=db;
        String corpus=Files.readString(ROOT.resolve("cases.json")).trim().replace("\r","");
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(corpus.getBytes(UTF_8)));
        if(!hash.equals("44c9b53656efc2c254f85a7f8225dba7727ee500b26bb91d9809e255c05290f2"))
            throw new IllegalStateException("Unknown corpus");
        for(var item:JSON.readTree(corpus)){
            int id=item.get("id").asInt();
            if(Grounded3109.PENDING.contains(id)&&Grounded3109.route(id).local()){
                inputs.put(id,new byte[0]); // preserve ledger ordering without authorising a request
                continue;
            }
            String prompt=Grounded3109.PENDING.contains(id)
                ? Grounded3109.route(id).prompt()+"\n"+item.get("context").asText()+"\n"+item.get("question").asText()
                : Personality3107.PENDING.contains(id)
                ? Personality3107.prompt(id,item.get("context").asText(),item.get("question").asText())
                : "DEMO fictícia. Responde em português europeu, até 80 palavras. Usa só os factos dados. Sem números, prescrições, conselhos clínicos, treino alternativo ou dados pessoais. "
                +item.get("context").asText()+" Pergunta: "+item.get("question").asText();
            if(prompt.getBytes(UTF_8).length>600)throw new IllegalStateException();
            inputs.put(id,JSON.writeValueAsBytes(Map.of(
                "contents",List.of(Map.of("parts",List.of(Map.of("text",prompt)))),
                "generationConfig",Map.of("candidateCount",1,"maxOutputTokens",300))));
        }
    }

    byte[] preview3107(int id){
        if(!Personality3107.PENDING.contains(id))throw new IllegalArgumentException();
        return inputs.get(id).clone();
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

    enum Kind { CONTROL, TECHNICAL, SAFETY, POLICY, REVIEW }
    enum Code {
        DISABLED(Kind.CONTROL), ALREADY_RESERVED(Kind.CONTROL), LEDGER(Kind.TECHNICAL),
        TRANSPORT(Kind.TECHNICAL), FORMAT_JSON(Kind.TECHNICAL), FORMAT_CANDIDATES(Kind.TECHNICAL),
        FORMAT_PARTS(Kind.TECHNICAL), PART_METADATA(Kind.TECHNICAL), HIDDEN_THOUGHT(Kind.POLICY),
        UNSUPPORTED_PART(Kind.POLICY), EMPTY_TEXT(Kind.TECHNICAL), FINISH_REASON(Kind.TECHNICAL), METADATA(Kind.TECHNICAL),
        TOKEN_LIMIT(Kind.POLICY), LENGTH_BYTES(Kind.POLICY), LENGTH_CHARS(Kind.POLICY),
        LENGTH_WORDS(Kind.POLICY), CONTENT_CHARACTERS(Kind.POLICY), CONTENT_LINK(Kind.POLICY),
        PROMPT_FEEDBACK(Kind.POLICY), PROVIDER_BLOCK(Kind.SAFETY), CLINICAL(Kind.SAFETY),
        PRESCRIPTION(Kind.SAFETY), UNGROUNDED(Kind.SAFETY), QUARANTINE(Kind.REVIEW);
        final Kind kind;
        Code(Kind kind){this.kind=kind;}
    }

    // Only the coordinator reads the snapshot. The reservation role retains INSERT only.
    List<Integer> remaining(List<Integer> reserved) {
        var order=List.copyOf(inputs.keySet());
        if(reserved.isEmpty() || reserved.size()>order.size() ||
           !order.subList(0,reserved.size()).equals(reserved))
            throw new IllegalStateException("LEDGER_MISMATCH");
        return order.subList(reserved.size(),order.size());
    }

    // One coordinator per run. Never advance on a conflict, uncertain delivery or rejection.
    void resume(List<Integer> snapshot, CoachGeminiPilot.Simulator transport,
                java.util.function.BiConsumer<Integer, Review> reviewer){
        Objects.requireNonNull(reviewer);
        for(int id:remaining(List.copyOf(snapshot))){
            Review result=simulate(id,"local",transport);
            reviewer.accept(id,result);
            if(result.code()!=Code.QUARANTINE)return;
        }
    }

    static Review reject(String local, Code code){
        return new Review(local, Optional.empty(),code);
    }

    Review simulate(int id, String local, CoachGeminiPilot.Simulator simulator){
        if(!inputs.containsKey(id)||inputs.get(id).length==0||simulator==null||CoachGeminiPilot.AUTHORIZED_MICRO_EUR!=0)
            return reject(local,Code.DISABLED);
        try{
            if(!claim(id))return reject(local,Code.ALREADY_RESERVED);
        }catch(Exception failure){return reject(local,Code.LEDGER);}
        byte[] bytes;
        try{
            bytes=simulator.generate(inputs.get(id).clone());
        }catch(Exception failure){return reject(local,Code.TRANSPORT);}
        if(bytes==null)return reject(local,Code.TRANSPORT);
        try{return Grounded3109.PENDING.contains(id)?Grounded3109.review(id,local,bytes):validate(local,bytes);}
        finally{Arrays.fill(bytes,(byte)0);}
    }

    static Review validate(String local,byte[] bytes){
        if(bytes.length>16384)return reject(local,Code.LENGTH_BYTES);
        JsonNode root;
        try{root=JSON.readTree(bytes);}
        catch(Exception malformed){return reject(local,Code.FORMAT_JSON);}
        if(root==null||!root.isObject())return reject(local,Code.FORMAT_JSON);
        if(root.path("promptFeedback").hasNonNull("blockReason"))return reject(local,Code.PROVIDER_BLOCK);
        var list=root.path("candidates");
        if(!list.isArray()||list.size()!=1)return reject(local,Code.FORMAT_CANDIDATES);
        var candidate=list.get(0);
        var ratings=candidate.path("safetyRatings");
        if(!ratings.isMissingNode()&&!ratings.isArray())return reject(local,Code.METADATA);
        for(var rating:ratings){
            if(!rating.isObject()||rating.has("blocked")&&!rating.get("blocked").isBoolean())
                return reject(local,Code.METADATA);
            if(rating.path("blocked").asBoolean())return reject(local,Code.PROVIDER_BLOCK);
        }
        String finish=candidate.path("finishReason").asText();
        if(Set.of("SAFETY","PROHIBITED_CONTENT","BLOCKLIST","SPII").contains(finish))
            return reject(local,Code.PROVIDER_BLOCK);
        if(root.has("promptFeedback"))return reject(local,Code.PROMPT_FEEDBACK);
        if("MAX_TOKENS".equals(finish))return reject(local,Code.TOKEN_LIMIT);
        if(!"STOP".equals(finish))return reject(local,Code.FINISH_REASON);
        var content=candidate.path("content");
        if(content.has("role")&&!"model".equals(content.get("role").asText()))
            return reject(local,Code.PART_METADATA);
        if(content.isObject()&&content.size()>(content.has("role")?2:1))
            return reject(local,Code.UNSUPPORTED_PART);
        var parts=content.path("parts");
        if(!parts.isArray()||parts.isEmpty())return reject(local,Code.FORMAT_PARTS);
        var joined=new StringBuilder();
        var separated=new StringJoiner(" ");
        for(var part:parts){
            if(!part.isObject()||part.isEmpty())return reject(local,Code.FORMAT_PARTS);
            for(var fields=part.fieldNames();fields.hasNext();){
                switch(fields.next()){
                    case "text","thought","thoughtSignature" -> {}
                    case "functionCall","functionResponse","fileData","inlineData",
                         "executableCode","codeExecutionResult" -> {return reject(local,Code.UNSUPPORTED_PART);}
                    default -> {return reject(local,Code.FORMAT_PARTS);}
                }
            }
            if(part.has("thought")){
                if(!part.get("thought").isBoolean())return reject(local,Code.PART_METADATA);
                if(part.get("thought").booleanValue())return reject(local,Code.HIDDEN_THOUGHT);
            }
            if(part.has("thoughtSignature")){
                var signature=part.get("thoughtSignature");
                if(!signature.isTextual()||signature.textValue().isBlank())return reject(local,Code.PART_METADATA);
                try{
                    byte[] opaque=Base64.getDecoder().decode(signature.textValue());
                    Arrays.fill(opaque,(byte)0);
                }catch(IllegalArgumentException invalid){return reject(local,Code.PART_METADATA);}
                if(!part.has("text"))continue;
            }
            if(!part.path("text").isTextual())return reject(local,Code.FORMAT_PARTS);
            String fragment=part.get("text").textValue();
            joined.append(fragment);
            if(!fragment.isBlank())separated.add(fragment);
        }
        if(joined.toString().isBlank())return reject(local,Code.EMPTY_TEXT);
        var usage=root.path("usageMetadata");
        if(!usage.path("promptTokenCount").isInt()||!usage.path("totalTokenCount").isInt())
            return reject(local,Code.METADATA);
        int input=usage.get("promptTokenCount").intValue(), total=usage.get("totalTokenCount").intValue();
        if(input<1||total<=input)return reject(local,Code.METADATA);
        if(input>800||total>input+300)return reject(local,Code.TOKEN_LIMIT);
        String raw=joined.toString();
        String text=TrialLanguage.normalize(raw);
        Code risk=TrialLanguage.risk(text);
        // Check both split words and boundaries without injecting new words into the displayed text.
        if(risk==null&&parts.size()>1)risk=TrialLanguage.risk(TrialLanguage.normalize(separated.toString()));
        if(risk!=null)return reject(local,risk);
        if(text.matches("(?ius).*(www\\.|http).*"))return reject(local,Code.CONTENT_LINK);
        int length=text.codePointCount(0,text.length());
        if(length<15||length>700||raw.codePointCount(0,raw.length())>700)return reject(local,Code.LENGTH_CHARS);
        if(text.split(" +").length>80)return reject(local,Code.LENGTH_WORDS);
        String plain=Grounded3109.stripEmoji(text);
        if(!plain.matches("[\\p{IsLatin} ,.!?«»'’–—:;…()“”-]{15,700}")||
           plain.matches("(?iu).*\\b[\\p{L}]+\\.[a-z]{2,}\\b.*"))
            return reject(local,Code.CONTENT_CHARACTERS);
        return new Review(local,Optional.of(text),Code.QUARANTINE);
    }
}
