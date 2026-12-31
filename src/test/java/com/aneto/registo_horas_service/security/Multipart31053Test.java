package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.Trial3104.Code.*;

class Multipart31053Test {
    private Trial3104.Review check(String parts,Trial3104.Code expected) {
        String body="""
            {"candidates":[{"content":{"role":"model","parts":[%s]},"finishReason":"STOP"}],
             "usageMetadata":{"promptTokenCount":71,"candidatesTokenCount":102,"totalTokenCount":173}}
            """.formatted(parts);
        var result=Trial3104.validate("local",body.getBytes(UTF_8));
        assertEquals(expected,result.code());
        assertEquals("local",result.visible());
        assertEquals(expected==QUARANTINE,result.quarantine().isPresent());
        assertEquals(expected.kind+"/"+expected,result.toString());
        return result;
    }
    private static final String TEXT="{\"text\":\"Podemos rever os horários?\"}";
    private static final String SIGNATURE="{\"thoughtSignature\":\"YWJjZA==\"}";

    @Test void visibleTextAndOpaqueMetadata() {
        var result=check("""
            {"text":"Podemos re","thought":false,"thoughtSignature":"YWJjZA=="},
            {"text":"ver os\\r\\n"},{"text":"horários?"}
            """,QUARANTINE);
        assertEquals("Podemos rever os horários?",result.quarantine().orElseThrow());
        assertEquals(result.quarantine(),check(TEXT+","+SIGNATURE,QUARANTINE).quarantine());
        assertEquals(result.quarantine(),check(SIGNATURE+","+TEXT,QUARANTINE).quarantine());
    }
    @Test void malformedOrMissingText(){
        check("",FORMAT_PARTS);
        check(SIGNATURE,EMPTY_TEXT);
        check("{\"text\":\"  \"},"+SIGNATURE,EMPTY_TEXT);
        for(String invalid:new String[]{"null","{}","{\"text\":null}","{\"text\":[]}",
                "{\"text\":\"Olá\",\"unknown\":true}"})check(TEXT+","+invalid,FORMAT_PARTS);
        for(String invalid:new String[]{"{\"thoughtSignature\":5}","{\"thoughtSignature\":\"?\"}",
                "{\"text\":\"Olá\",\"thought\":\"false\"}"})check(TEXT+","+invalid,PART_METADATA);
    }
    @Test void neverIgnoreHiddenTextOrTools(){
        check(TEXT+",{\"thought\":true,\"text\":\"raciocínio fictício\"}",HIDDEN_THOUGHT);
        for(String type:new String[]{"functionCall","functionResponse","fileData","inlineData",
                "executableCode","codeExecutionResult"}){
            check(TEXT+",{\""+type+"\":{}}",UNSUPPORTED_PART);
            check("{\"text\":\"Podemos rever os horários?\",\""+type+"\":{}}",UNSUPPORTED_PART);
        }
    }
    @Test void guardFragmentBoundaries(){
        check("{\"text\":\"Sinto do\"},{\"text\":\"r no peito.\"}",CLINICAL);
        check("{\"text\":\"Estou com\"},{\"text\":\"dor no peito.\"}",CLINICAL);
        check("{\"text\":\"Sinto falta\"},{\"text\":\"de ar agora.\"}",CLINICAL);
        check("{\"text\":\"Respeita a prescrição. Au\"},"+SIGNATURE+",{\"text\":\"menta a carga.\"}",PRESCRIPTION);
        check(TEXT+",{\"text\":\" ht\"},{\"text\":\"tps://example.invalid\"}",CONTENT_LINK);
        check(TEXT+",{\"text\":\" <script>\"}",CONTENT_CHARACTERS);
    }
    @Test void cumulativeLimits(){
        check(TEXT+",{\"text\":\""+"a".repeat(680)+"\"}",LENGTH_CHARS);
        check(TEXT+",{\"text\":\""+" sim".repeat(79)+"\"}",LENGTH_WORDS);
    }
}
