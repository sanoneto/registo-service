package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.ExerciseClassificationProposalRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import jakarta.validation.Validator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@Profile("((prod | production) & !dev & !test) | (test & fitness-lab & !prod & !production)")
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("${training.catalog.dynamic:false} && ${training.prescription.v1-only:false} && (${training.prescription.commercial:false} || ${training.prescription.fitness-controlled:false})")
class CommercialCatalogueConfiguration {
    @Bean
    TechnicalCatalogue commercialTechnicalCatalogue(ExerciseClassificationProposalRepository proposals,
            ExerciseRepository exercises, Validator validator) throws java.io.IOException {
        var technical=new TechnicalCatalogue(proposals,exercises,validator);
        technical.loadEvidence();
        return technical;
    }
}

