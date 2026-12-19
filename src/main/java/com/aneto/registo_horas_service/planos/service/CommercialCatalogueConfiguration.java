package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.ExerciseClassificationProposalRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import jakarta.validation.Validator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@Profile("(prod | production) & !dev & !test")
@ConditionalOnProperty(name={"training.catalog.dynamic","training.prescription.v1-only",
    "training.prescription.commercial","training.prescription.persistence"},havingValue="true")
class CommercialCatalogueConfiguration {
    @Bean
    TechnicalCatalogue commercialTechnicalCatalogue(ExerciseClassificationProposalRepository proposals,
            ExerciseRepository exercises, Validator validator) throws java.io.IOException {
        var technical=new TechnicalCatalogue(proposals,exercises,validator);
        technical.loadEvidence();
        return technical;
    }
}

