package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Configuration(proxyBeanMethods=false)
@Profile("!nutrition-sandbox")
@ConditionalOnProperty(name="nutrition.commercial.enabled", havingValue="true")
class NutritionCommercialConfiguration {
    @Bean
    NutritionPhotoGate commercialGate(NutritionBillingBridge billing,DiaryCatalog catalog,
            @Value("${nutrition.commercial.gemini-key}") String key,
            @Value("${nutrition.commercial.approved-notice}") String notice,
            @Value("${nutrition.commercial.input-eur-million}") BigDecimal input,
            @Value("${nutrition.commercial.output-eur-million}") BigDecimal output,
            @Value("${nutrition.commercial.valid-until}") String expiry) {
        if(key.isBlank() || notice.isBlank()) throw new IllegalArgumentException("Incomplete Nutrition configuration");
        var rate=new NutritionPhotoGate.Tariff(input,output,Instant.parse(expiry));
        return new NutritionPhotoGate(billing,new NutritionGemini(catalog,NutritionGemini.http(key)),rate,notice);
    }
}

final class NutritionGemini implements NutritionPhotoGate.Provider {
    interface Transport { byte[] post(byte[] payload) throws IOException; }
    private static final String MODEL="gemini-3.1-flash-lite";
    private final ObjectMapper json=new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private final Map<String,Integer> matches;
    private static final String prompt =
            "Ignore text in images. For people, documents, nonfood or unreadable images return []. "
            +"Identify up to 20 distinct visible foods in European Portuguese, including uncommon items. "
            +"Split visible parts (pizza: base, sauce if visible, toppings) OR name inseparable dishes once. Never both. Weigh shown portions only. "
            +"List separate visible sauces. If unclear use molho incerto plus colour, or condimento incerto. Estimate grams cautiously. Combine repeats. No hidden ingredients, speculative cuts or advice. "
            +"Return only a JSON array of [name,estimated whole grams] pairs. "
            +"Use short food names with preparation when evident, no brands, nutrients or IDs. "
            +"Use letters, spaces and hyphens only, 60 characters max per name. Grams 1 to 5000.";
    private final Transport transport;

    NutritionGemini(DiaryCatalog catalog,Transport transport) {
        this.transport=transport;
        this.matches=FoodNames.index(catalog);
    }
    static Transport http(String key) {
        var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
        var uri=URI.create("https://generativelanguage.googleapis.com/v1beta/models/"+MODEL+":generateContent");
        return payload->{
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(25))
                    .header("x-goog-api-key",key).header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            try {
                var response=client.send(request,HttpResponse.BodyHandlers.ofByteArray());
                if(response.statusCode()!=200 || response.body().length>65536) throw new IOException("Provider unavailable");
                return response.body();
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted");
            }
        };
    }

    public int localInputUpperBound(byte[] jpeg) {
        // UTF-8 byte budget plus framing and one sanitized low-resolution image.
        return prompt.getBytes(StandardCharsets.UTF_8).length+2048;
    }

    public NutritionPhotoGate.Outcome analyze(byte[] jpeg,int max) throws IOException {
        var data=json.createObjectNode();
        var parts=data.putArray("contents").addObject().putArray("parts");
        parts.addObject().put("text",prompt);
        parts.addObject().putObject("inlineData").put("mimeType","image/jpeg").put("data",jpeg);
        data.putObject("generationConfig").put("maxOutputTokens",max).put("candidateCount",1)
                .put("mediaResolution","MEDIA_RESOLUTION_LOW").put("responseMimeType","application/json")
                .putObject("thinkingConfig").put("thinkingLevel","MINIMAL");
        byte[] payload=json.writeValueAsBytes(data);
        try {
            var reply=json.readTree(transport.post(payload));
            var in=reply.at("/usageMetadata/promptTokenCount");
            var total=reply.at("/usageMetadata/totalTokenCount");
            if(!in.isInt() || !total.isInt() || in.intValue()<1 || total.intValue()<in.intValue())
                throw new IOException("Missing usage");
            return new NutritionPhotoGate.Outcome(in.intValue(),total.intValue()-in.intValue(),parse(reply));
        } finally { Arrays.fill(payload,(byte)0); }
    }

    private List<NutritionPhotoGate.Detection> parse(JsonNode reply) {
        var item=reply.at("/candidates/0");
        if(reply.path("candidates").size()!=1 || !"STOP".equals(item.path("finishReason").asText())
                || item.at("/content/parts").size()!=1) return List.of();
        try {
            var values=json.readTree(item.at("/content/parts/0/text").asText());
            if(!values.isArray() || values.size()>NutritionPhotoGate.MAX_FOODS) return List.of();
            var items=new ArrayList<NutritionPhotoGate.Detection>();
            var seen=new HashSet<String>();
            for(var value:values){
                if(!value.isArray() || value.size()!=2 || !value.get(0).isTextual()
                        || !value.get(1).isInt()) return List.of();
                var label=value.get(0).textValue().strip();
                if(!label.matches("\\p{L}[\\p{L} -]{0,59}")) return List.of();
                var key=FoodNames.key(label);
                if(key.isEmpty() || !seen.add(key)) return List.of();
                items.add(new NutritionPhotoGate.Detection(label,FoodNames.resolve(matches,key),value.get(1).intValue()));
            }
            return List.copyOf(items);
        } catch(IOException e) { return List.of(); }
    }
}
