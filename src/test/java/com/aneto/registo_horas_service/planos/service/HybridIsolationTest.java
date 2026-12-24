package com.aneto.registo_horas_service.planos.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.junit.jupiter.api.Assertions.assertEquals;

class HybridIsolationTest {
    @Test void onlyExplicitNonCommercialDevMayLoadThePolicy() {
        var runner = new ApplicationContextRunner().withUserConfiguration(HybridTrainingPolicy.class);
        runner.withPropertyValues("spring.profiles.active=dev").run(ctx -> assertEquals(0,ctx.getBeansOfType(HybridTrainingPolicy.class).size()));
        var enabled = runner.withPropertyValues("training.prescription.hybrid-dev=true");
        for (String profile : new String[]{"prod","dev,production","dev","test"}) {
            enabled.withPropertyValues("spring.profiles.active="+profile).run(ctx ->
                    assertEquals(profile.contains("prod") ? 0 : 1,ctx.getBeansOfType(HybridTrainingPolicy.class).size()));
        }
        for (String flag : new String[]{"commercial","v1-only"})
            enabled.withPropertyValues("spring.profiles.active=dev","training.prescription."+flag+"=true")
                    .run(ctx -> assertEquals(0,ctx.getBeansOfType(HybridTrainingPolicy.class).size()));
    }
}
