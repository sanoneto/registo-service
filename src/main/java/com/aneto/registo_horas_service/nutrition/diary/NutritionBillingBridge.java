package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name="nutrition.diary.billing-enabled",havingValue="true")
final class NutritionBillingBridge {
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json=new ObjectMapper();
    private final URI root;
    private final UUID owner;
    private final boolean sandbox;
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(NutritionBillingBridge.class);

    @Autowired
    NutritionBillingBridge(@Value("${nutrition.diary.pilot-admin}") UUID owner, Environment env) {
        this(owner,env.acceptsProfiles(Profiles.of("nutrition-sandbox & !production & !prod")),
                URI.create("http://billing-service:8084/api/v1/billing/"));
    }

    NutritionBillingBridge(UUID owner,boolean sandbox,URI root) {
        this.root=root;
        this.owner=owner;
        this.sandbox=sandbox;
    }

    private JsonNode call(UUID actor,String path,boolean post) {
        return exchange(actor,path,post,false);
    }

    @Value("${nutrition.commercial.service-key:}")
    private String serviceKey;

    private JsonNode exchange(UUID actor,String path,boolean post,boolean paid) {
        return exchange(actor,path,post,paid,null);
    }

    private JsonNode exchange(UUID actor,String path,boolean post,boolean paid,String payload) {
        if((paid ? sandbox || owner.equals(actor) : !owner.equals(actor)) || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes ctx))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        String bearer=ctx.getRequest().getHeader("Authorization");
        if(bearer==null || !bearer.startsWith("Bearer ") || bearer.length()<=7)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var request=HttpRequest.newBuilder(root.resolve(path)).header("Authorization",bearer)
                .timeout(Duration.ofSeconds(paid?15:2)).header("Accept","application/json");
        if(paid) {
            if(serviceKey==null || !serviceKey.matches("[a-zA-Z0-9_-]{43,128}"))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            request.header("X-Nutrition-Service",serviceKey);
        }
        if(payload!=null) request.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(payload));
        else if(post) request.POST(HttpRequest.BodyPublishers.noBody());
        try {
            var response=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()==403 || response.statusCode()==401)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            if(response.statusCode()==200) {
                JsonNode body=json.readTree(response.body());
                if(body!=null) return body;
            }
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch(IOException e) {
            LOG.warn("Nutrition Billing unavailable");
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    SimulatedBilling.Status status(UUID actor,SimulatedBilling.Status local) {
        if(!owner.equals(actor)) return local;
        if(!sandbox) {
            // Access to the existing free pilot never depends on payment infrastructure.
            try {
                var policy=call(actor,"nutrition/pilot",false);
                if("PLUS_PILOT".equals(policy.path("plan").asText())
                        && policy.path("monthly").asInt()==local.allowance()
                        && policy.path("daily").asInt()==local.dailyLimit()
                        && policy.path("priceCents").asInt()==local.price().movePointRight(2).intValueExact()
                        && policy.path("chargedCents").asInt(-1)==0
                        && !policy.path("checkout").asBoolean(true) && !policy.path("paidAi").asBoolean(true))
                    return new SimulatedBilling.Status("Plus · Piloto gratuito",local.price(),local.until(),
                        local.active(),local.consentAt(),local.notice(),local.used(),local.today(),
                        local.allowance(),local.dailyLimit(),local.simulatedEur(),local.chargedEur());
            } catch(ResponseStatusException unavailable) {
                LOG.warn("Nutrition pilot using local limits, Billing status {}",unavailable.getStatusCode().value());
            }
            return local;
        }
        var balance=call(actor,"nutrition-test/quota",false);
        int remaining=balance.path("remaining").asInt(-1);
        long end=balance.path("expiresAt").asLong();
        boolean current=java.util.Set.of("active","ending").contains(balance.path("state").asText())
                && end>Instant.now().getEpochSecond();
        if(!current || remaining<0 || remaining>local.allowance())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        int used=local.allowance()-remaining;
        return new SimulatedBilling.Status("Plus · Teste",local.price(),
                Instant.ofEpochSecond(end).atZone(DiaryService.LISBON).toLocalDate(),local.active(),
                local.consentAt(),local.notice(),used,local.today(),local.allowance(),local.dailyLimit(),
                SimulatedBilling.MAX_COST.multiply(java.math.BigDecimal.valueOf(used)),local.chargedEur());
    }

    boolean sandbox() {return sandbox;}

    void reserve(UUID actor,UUID request) {
        if(!sandbox) return;
        requireReservation(call(actor,"nutrition-test/mock-reservations/"+request,true));
    }

    void reservePlus(UUID actor,UUID request) {
        requireReservation(exchange(actor,"nutrition/plus/reservations/"+request,true,true));
    }

    void settlePlus(UUID actor,UUID request,int input,int output,long cost) {
        String payload=json.createObjectNode().put("inputTokens",input).put("outputTokens",output)
                .put("microEur",cost).toString();
        if(!exchange(actor,"nutrition/plus/settlements/"+request,true,true,payload).asBoolean())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    static void requireReservation(JsonNode reply) {
        // Only a new reservation may initiate an analysis.
        switch(reply.asText()) {
            case "RESERVED" -> {return;}
            case "DENIED" -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            case "DUPLICATE" -> throw new ResponseStatusException(HttpStatus.CONFLICT);
            default -> throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
