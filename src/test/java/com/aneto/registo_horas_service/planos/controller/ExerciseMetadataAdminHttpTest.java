package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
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
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class ExerciseMetadataAdminHttpTest {
    @Test
    void requiresSignedProfessionalIdentityForVerification() throws Exception {
        String key = UUID.randomUUID().toString();
        var service = mock(ExerciseMetadataService.class);
        var authorization = new TrainingExecutionAuthorization(mock(PlanoService.class),
                mock(PlanoDbStorage.class), new ClinicalEligibilityService());
        var principal = new SecurityContextHolderAwareRequestFilter();
        principal.afterPropertiesSet();
        var mvc = standaloneSetup(new ExerciseMetadataAdminController(service, authorization))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new GatewayAuthFilter(TrainingBearerTestSupport.identity(key)), principal).build();
        var root = "/api/v1/planos/exercicios/admin";
        try {
            mvc.perform(get(root).header("X-User-Roles", "ROLE_ADMIN")).andExpect(status().isUnauthorized());
            mvc.perform(get(root).header("Authorization", bearer(key, "USER")).header("X-User-Roles", "ROLE_ADMIN"))
                    .andExpect(status().isForbidden());
            mvc.perform(post(root + "/12/review").header("Authorization", bearer(key, "ADMIN"))
                            .contentType("application/json").content("{\"revision\":0,\"decision\":\"VERIFIED\",\"justification\":\"fixture\"}"))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(service);
            mvc.perform(post(root + "/12/review").header("Authorization", bearer(key, "ESPECIALISTA"))
                            .contentType("application/json").content("{\"revision\":0,\"decision\":\"VERIFIED\",\"justification\":\"fixture\"}"))
                    .andExpect(status().isOk());
            verify(service).review(12L, 0L,
                    com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State.VERIFIED, "fixture", java.util.UUID.nameUUIDFromBytes("fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
            mvc.perform(get(root + "/schema").header("Authorization", bearer(key, "ADMIN")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.optPhases.length()").value(5));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String bearer(String key, String role) {
        return "Bearer " + Jwts.builder().setSubject("fixture").claim("roles", List.of(role))
                .setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(key.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
