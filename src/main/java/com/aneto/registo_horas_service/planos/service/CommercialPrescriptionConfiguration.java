package com.aneto.registo_horas_service.planos.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
@Profile("(prod | production) & !dev & !test")
@ConditionalOnProperty(prefix = "training.prescription", name = {"commercial", "persistence", "v1-only"}, havingValue = "true")
@Import(PrescriptionGeneration.class)
class CommercialPrescriptionConfiguration {
    // Release perimeter only. Current professional verification remains mandatory in the catalogue.
    static final Set<Long> RELEASE_IDS = Set.of(37L,38L,41L,42L,44L,47L,48L,49L,50L,52L,
            55L,57L,65L,71L,76L,79L,86L,97L,150L,196L);

    CommercialPrescriptionConfiguration(Environment env) {
        boolean dynamic = env.getProperty("training.catalog.dynamic", Boolean.class, false);
        var configured = env.getProperty("training.prescription.catalog-ids", "");
        if (dynamic && !configured.isBlank()) throw new IllegalStateException("Conflicting catalogue policies");
        var ids = dynamic ? Set.<Long>of() : Arrays.stream(env.getRequiredProperty("training.prescription.catalog-ids").split(",", -1))
                .map(Long::valueOf).collect(Collectors.toSet());
        if ((!dynamic && ids.isEmpty()) || !RELEASE_IDS.containsAll(ids)
                || env.getProperty("training.ai-personalization.provider-enabled", Boolean.class, false)
                || env.getProperty("catalog.classification.provider-enabled", Boolean.class, false))
            throw new IllegalStateException("Unsafe commercial prescription configuration");
    }

    static boolean validSubject(String value) {
        if (value == null || value.startsWith("00000000-0000-")) return false;
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}

