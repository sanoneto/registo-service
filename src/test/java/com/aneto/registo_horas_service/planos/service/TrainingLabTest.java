package com.aneto.registo_horas_service.planos.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import java.util.Set;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class TrainingLabTest {
    private final ApplicationContextRunner lab = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("spring.config.location=file:./docs/training-lab.properties")
            .withUserConfiguration(ProtocolRegistry.class, HybridTrainingPolicy.class);

    @Test void devOnly() {
        lab.withPropertyValues("spring.profiles.active=dev,training-lab").run(ctx -> {
            assertNotNull(ctx.getBean(HybridTrainingPolicy.class));
            assertEquals(Set.of("nasm_estabilizacao","nasm_resistencia_forca","nasm_hipertrofia",
                    "nasm_forca_maxima","nasm_potencia"),ctx.getBean(ProtocolRegistry.class).rules()
                    .stream().map(ProtocolRegistry.Rule::id).collect(Collectors.toSet()));
            assertEquals(29,Set.of(ctx.getEnvironment().getRequiredProperty("training.prescription.catalog-ids").split(",")).size());
            assertEquals("false",ctx.getEnvironment().getProperty("training.ai-personalization.provider-enabled"));
        });
        for(String profiles:Set.of("dev","dev,training-lab,prod","dev,training-lab,production","dev,training-lab,cert47"))
            lab.withPropertyValues("spring.profiles.active="+profiles).run(ctx ->
                    assertTrue(ctx.getBeansOfType(HybridTrainingPolicy.class).isEmpty()));
        for(String flag:Set.of("commercial","v1-only"))
            lab.withPropertyValues("spring.profiles.active=dev,training-lab","training.prescription."+flag+"=true")
                    .run(ctx -> assertTrue(ctx.getBeansOfType(HybridTrainingPolicy.class).isEmpty()));
    }
}
