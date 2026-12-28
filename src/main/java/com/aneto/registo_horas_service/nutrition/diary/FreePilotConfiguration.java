package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import java.math.BigDecimal;
import java.time.Instant;

@Configuration(proxyBeanMethods=false)
@Profile("!nutrition-sandbox")
@ConditionalOnProperty(name="nutrition.free-pilot.enabled",havingValue="true")
class FreePilotConfiguration {
    @Bean
    NutritionPhotoGate pilotGate(FreePilot ledger, DiaryCatalog catalog,
            @Value("${nutrition.free-pilot.gemini-key}") String key,
            @Value("${nutrition.free-pilot.input-eur-million}") BigDecimal input,
            @Value("${nutrition.free-pilot.output-eur-million}") BigDecimal output,
            @Value("${nutrition.free-pilot.valid-until}") String expiry) {
        if(key.isBlank()) throw new IllegalArgumentException("Missing pilot key");
        var rate=new NutritionPhotoGate.Tariff(input,output,Instant.parse(expiry));
        return new NutritionPhotoGate(ledger,new NutritionGemini(catalog,NutritionGemini.http(key)),rate,FreePilot.NOTICE);
    }
}
