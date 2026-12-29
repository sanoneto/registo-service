package com.aneto.registo_horas_service.planos.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class ExternalReleaseGateTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ExternalObservationPolicy.class);
    private static final String FITNESS = "training.prescription.fitness-controlled=true";
    private static final String EXTERNAL = "training.prescription.external-observations=true";

    @Test void productionRequiresBothGates() {
        var prod = context.withPropertyValues("spring.profiles.active=prod");
        prod.withPropertyValues(FITNESS).run(c -> assertThat(c).doesNotHaveBean(ExternalObservationPolicy.class));
        prod.withPropertyValues(EXTERNAL).run(c -> assertThat(c).doesNotHaveBean(ExternalObservationPolicy.class));
        prod.withPropertyValues(FITNESS, EXTERNAL).run(c -> assertThat(c).hasSingleBean(ExternalObservationPolicy.class));
    }

    @Test void mixedProductionAndLaboratoryProfilesAreRejected() {
        context.withPropertyValues("spring.profiles.active=production,fitness-lab", FITNESS, EXTERNAL)
                .run(c -> assertThat(c).doesNotHaveBean(ExternalObservationPolicy.class));
        context.withPropertyValues("spring.profiles.active=test,fitness-lab", FITNESS, EXTERNAL)
                .run(c -> assertThat(c).hasSingleBean(ExternalObservationPolicy.class));
    }
}
