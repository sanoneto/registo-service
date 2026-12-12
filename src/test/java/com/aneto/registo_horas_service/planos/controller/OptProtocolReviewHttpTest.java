package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.GatewayAuthFilter;
import com.aneto.registo_horas_service.security.TrainingBearerTestSupport;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servletapi.SecurityContextHolderAwareRequestFilter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class OptProtocolReviewHttpTest {
    @Test
    void requiresSignedSpecialistAndValidatesTransitionRequest() throws Exception {
        var key = UUID.randomUUID().toString();
        var registry = new ProtocolRegistry();
        var policy = new OptPhasePolicy(registry, mock(ExerciseCatalogMetadataRepository.class));
        var authorization = new TrainingExecutionAuthorization(mock(PlanoService.class),
                mock(PlanoDbStorage.class), new ClinicalEligibilityService());
        var principal = new SecurityContextHolderAwareRequestFilter();
        principal.afterPropertiesSet();
        var mvc = standaloneSetup(new OptProtocolReviewController(registry, policy,
                new PhaseTransitionService(registry, policy), authorization))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new GatewayAuthFilter(TrainingBearerTestSupport.identity(key)), principal).build();
        var root = "/api/v1/planos/protocolos/opt";
        try {
            mvc.perform(get(root)).andExpect(status().isUnauthorized());
            mvc.perform(get(root).header("Authorization", bearer(key, "USER")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(root).header("Authorization", bearer(key, "ESPECIALISTA")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(5));
            mvc.perform(post(root + "/transition").header("Authorization", bearer(key, "ESPECIALISTA"))
                    .contentType("application/json").content("{}")).andExpect(status().isBadRequest());
            mvc.perform(post(root + "/transition").header("Authorization", bearer(key, "ESPECIALISTA"))
                    .contentType("application/json").content("""
                        {"requestedProtocolId":"nasm_potencia","readiness":{"screening":"INCOMPLETE","goal":"POWER",
                         "observedPreparation":[],"capacity":"NEEDS_ADAPTATION","recentSessions":[]}}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$.action").value("PROFESSIONAL_REVIEW"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String bearer(String key, String role) {
        return "Bearer " + Jwts.builder().setSubject("synthetic-opt-reviewer").claim("roles", List.of(role))
                .setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(key.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
