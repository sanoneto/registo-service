package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.Set;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="training.prescription.fitness-controlled", havingValue="true")
class FitnessRoutesConfiguration {
    @Bean
    FitnessRoutes fitnessRoutes(Environment env, ExerciseRepository catalogue, ExerciseVideoReviewService reviews,
                                HybridTrainingPolicy policy) {
        var routes = new FitnessRoutes(env.getRequiredProperty("training.prescription.fitness-routes"),catalogue,reviews);
        verify(env,routes);
        return routes;
    }

    static void verify(Environment env, FitnessRoutes routes) {
        boolean prod = env.matchesProfiles("prod","production");
        if (prod == env.matchesProfiles("dev","test") || prod != env.getProperty("training.prescription.commercial",Boolean.class,false)
                || prod == env.getProperty("training.prescription.hybrid-dev",Boolean.class,false)
                || !env.getProperty("training.prescription.persistence",Boolean.class,false)
                || env.getProperty("training.prescription.v1-only",Boolean.class,false)
                || env.getProperty("training.catalog.dynamic",Boolean.class,false)
                || env.getProperty("training.ai-personalization.provider-enabled",Boolean.class,false)
                || env.getProperty("catalog.classification.provider-enabled",Boolean.class,false))
            throw new IllegalStateException("Unsafe Fitness configuration");
        var ids = Arrays.stream(env.getRequiredProperty("training.prescription.catalog-ids").split(",",-1))
            .map(Long::valueOf).toList();
        if (!Set.copyOf(ids).equals(routes.ids())) throw new IllegalStateException("Fitness catalogue mismatch");
    }

    @Configuration(proxyBeanMethods=false)
    @Profile("(prod | production) & !dev & !test")
    @ConditionalOnProperty(name="training.prescription.fitness-controlled", havingValue="true")
    @Import(PrescriptionGeneration.class)
    static class ControlledRelease {
        @Bean HybridTrainingPolicy controlledHybridPolicy() { return new HybridTrainingPolicy(); }
    }
}