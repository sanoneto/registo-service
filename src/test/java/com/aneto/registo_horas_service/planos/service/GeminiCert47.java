package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.math.BigDecimal;

// Only instantiated by the isolated DEV certification on synthetic catalogue data.
final class GeminiCert47 extends CommercialSimulation {
    private static final String MODEL="gemini-3.8-flash";
    private final ObjectMapper json;
    private final TrainingAiQuotaService quotas;
    private int attempts;

    GeminiCert47(TrainingAiQuotaService quota,ObjectMapper mapper){
        super(quota,mapper);
        this.quotas=quota;
        this.json=mapper.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS,DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
            DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    private JsonNode post(String operation,Object payload) {
        var key=System.getenv("GEMINI_API_KEY");
        if(key==null || key.isBlank() || !"cert47-dev".equals(System.getenv("PROACT_CERT47"))
            || !Instant.now().isBefore(Instant.parse("2026-12-31T23:58:00Z"))
            || !"true".equals(System.getProperty("jdk.httpclient.disableRetryConnect"))
            || Boolean.getBoolean("jdk.httpclient.enableAllMethodRetry"))
            throw new IllegalStateException("Transporte DEV bloqueado");
        try(var client=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build()){
            var req=HttpRequest.newBuilder(URI.create("https://generativelanguage.googleapis.com/v1beta/models/"+MODEL+":"+operation))
                .timeout(Duration.ofSeconds(45)).header("x-goog-api-key",key)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(payload))).build();
            var response=client.send(req,HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200) throw new IllegalStateException(operation+" HTTP "+response.statusCode());
            return json.readTree(response.body());
        }catch(HttpTimeoutException e){throw new CompletionException(new TimeoutException());}
        catch(InterruptedException e){ Thread.currentThread().interrupt();throw new IllegalStateException("Interrompido"); }
        catch(java.io.IOException | IllegalArgumentException e){throw new IllegalStateException("Erro de transporte DEV");}
    }

    @Override synchronized AiPersonalizationGateway.Reply send(Offer offer,int cap,int timeout,ExecutorService executor){
        if(cap!=1200 || attempts>=3) throw new TrainingAiQuotaService.LimitReached();
        var id=command();
        String body;
        try { body=json.writeValueAsString(offer); }
        catch(Exception ex){throw new IllegalStateException("Pedido inválido");}
        var contents=List.of(Map.of("role","user","parts",List.of(Map.of("text",AiPersonalizationGateway.SYSTEM+"\n"+body))));
        var request=Map.of("contents",contents,"generationConfig",Map.of("maxOutputTokens",cap,
            "responseMimeType","application/json","thinkingConfig",Map.of("thinkingLevel","LOW")));
        int input=post("countTokens",Map.of("contents",contents)).path("totalTokens").asInt(-1);
        if(input<1 || input>10000 || TrainingAiQuotaService.nanoUsd(input,cap)*3>100000000)
            throw new TrainingAiQuotaService.LimitReached();
        quotas.reserveFinancial(id,input,cap);
        attempts++;
        long start=System.nanoTime();
        String status="UNKNOWN";
        Integer in=null,out=null;
        try{
            var response=post("generateContent",request);
            var usage=response.path("usageMetadata");
            int p=usage.path("promptTokenCount").asInt(-1);
            int generated=usage.path("candidatesTokenCount").asInt(0)+usage.path("thoughtsTokenCount").asInt(0);
            if(p<1 || generated<0 || p+generated!=usage.path("totalTokenCount").asInt(-1))
                throw new IllegalStateException("Consumo não confirmado");
            in=p;out=generated;status="FAILED";
            var candidate=response.path("candidates").path(0);
            if(p!=input || generated>cap || !"STOP".equals(candidate.path("finishReason").asText())
                || !response.path("modelVersion").asText().startsWith(MODEL))
                throw new IllegalStateException("Limite, modelo ou contagem divergente");
            Advice answer;
            try { answer=json.readValue(candidate.path("content").path("parts").path(0).path("text").asText(),Advice.class); }
            catch(Exception e){throw new IllegalStateException("Resposta inválida");}
            status="SETTLED";
            return new AiPersonalizationGateway.Reply(answer,null,new Metrics(MODEL,1,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start),(long)p,(long)generated,
                BigDecimal.valueOf(TrainingAiQuotaService.nanoUsd(p,generated),9)));
        } catch(CompletionException ex){ status="TIMEOUT";throw ex; }
        finally { quotas.reconcile(id,status,in,out,TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)); }
    }
}
