package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;




@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="training.prescription.fitness-controlled", havingValue="true")
class FitnessRoutesConfiguration {
    @Bean
    FitnessRoutes fitnessRoutes(Environment env, ExerciseRepository catalogue, ExerciseVideoReviewService reviews) {
        var routes = new FitnessRoutes(env.getRequiredProperty("training.prescription.fitness-routes"),catalogue,reviews);
        verify(env,routes);
        return routes;
    }

    static void verify(Environment env, FitnessRoutes routes) {
        boolean prod = env.matchesProfiles("prod","production");
        if (prod == env.matchesProfiles("dev","test") || prod != env.getProperty("training.prescription.commercial",Boolean.class,false)
                || env.getProperty("training.prescription.hybrid-dev",Boolean.class,false)
                || !env.getProperty("training.prescription.persistence",Boolean.class,false)
                || !env.getProperty("training.prescription.v1-only",Boolean.class,false)
                || !env.getProperty("training.catalog.dynamic",Boolean.class,false)
                || env.getProperty("training.ai-personalization.provider-enabled",Boolean.class,false)
                || env.getProperty("catalog.classification.provider-enabled",Boolean.class,false))
            throw new IllegalStateException("Unsafe Fitness configuration");
        if (!env.getProperty("training.prescription.catalog-ids","").isBlank())
            throw new IllegalStateException("Dynamic V1 must remain unrestricted by Fitness");
    }
}
