package com.aneto.registo_horas_service.planos.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CommercialPrescriptionTest {
    private ApplicationContextRunner context(String profiles) {
        return new ApplicationContextRunner().withInitializer(ctx -> {
            ctx.getEnvironment().setActiveProfiles(profiles.split(","));
            for (Class<?> dependency : PrescriptionGeneration.class.getConstructors()[0].getParameterTypes())
                ctx.getBeanFactory().registerSingleton(dependency.getSimpleName(), mock(dependency));
        }).withUserConfiguration(CommercialPrescriptionConfiguration.class, DemoReviewerAssignment.class);
    }
    private static final String PERSIST = "training.prescription.persistence=true";
    private static final String ENABLE = "training.prescription.commercial=true";
    private static final String LIMIT = "training.prescription.v1-only=true";
    private static final String IDS = "training.prescription.catalog-ids=37,49,150";

    @Test void defaultDisabledAndNoMixedProfiles() {
        for (String profile : new String[]{"prod","production","test,prod","production,dev"}) {
            context(profile).withPropertyValues(PERSIST,LIMIT,IDS).run(c ->
                    assertThat(c).doesNotHaveBean(PrescriptionGeneration.class).doesNotHaveBean(DemoReviewerAssignment.class));
        }
        context("prod,test").withPropertyValues(PERSIST,ENABLE,LIMIT,IDS).run(c ->
                assertThat(c).doesNotHaveBean(PrescriptionGeneration.class).doesNotHaveBean(DemoReviewerAssignment.class));
    }

    @Test void commercialOnlyWithExplicitConfiguration() {
        context("production").withPropertyValues(PERSIST,ENABLE,LIMIT,IDS).run(c ->
                assertThat(c).hasSingleBean(PrescriptionGeneration.class).doesNotHaveBean(DemoReviewerAssignment.class));
        context("prod").withPropertyValues(PERSIST,ENABLE,IDS).run(c ->
                assertThat(c).doesNotHaveBean(PrescriptionGeneration.class));
        context("dev").withPropertyValues(PERSIST).run(c ->
                assertThat(c).hasSingleBean(PrescriptionGeneration.class).hasSingleBean(DemoReviewerAssignment.class));
    }

    @Test void rejectSyntheticCatalogueAndExternalAi() {
        context("prod").withPropertyValues(PERSIST,ENABLE,LIMIT,"training.prescription.catalog-ids=890002")
                .run(c -> assertThat(c).hasFailed());
        context("prod").withPropertyValues(PERSIST,ENABLE,LIMIT,IDS,"training.ai-personalization.provider-enabled=true")
                .run(c -> assertThat(c).hasFailed());
        assertThat(CommercialPrescriptionConfiguration.validSubject("00000000-0000-4000-8000-000000000101")).isFalse();
        assertThat(CommercialPrescriptionConfiguration.validSubject("labpt")).isFalse();
        assertThat(CommercialPrescriptionConfiguration.validSubject(java.util.UUID.randomUUID().toString())).isTrue();
    }
}
