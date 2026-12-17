package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.planos.dto.Prescription;
import com.aneto.registo_horas_service.planos.service.PrescriptionOrchestrator;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.security.GatewayAuthFilter;
import com.aneto.registo_horas_service.security.TrainingBearerTestSupport;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servletapi.SecurityContextHolderAwareRequestFilter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class PrescriptionPreviewHttpTest {
    @Test
    void requiresAnExplicitFlagAndADevelopmentOrTestProfile() {
        var runner = new ApplicationContextRunner().withUserConfiguration(PrescriptionPreviewController.class)
                .withBean(PrescriptionOrchestrator.class, () -> mock(PrescriptionOrchestrator.class))
                .withInitializer(ctx -> ctx.getBeanFactory().registerSingleton("authorization", mock(TrainingExecutionAuthorization.class)));
        runner.withPropertyValues("spring.profiles.active=dev").run(ctx ->
                assertTrue(ctx.getBeansOfType(PrescriptionPreviewController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=dev,prod", "training.prescription.preview=true").run(ctx ->
                assertTrue(ctx.getBeansOfType(PrescriptionPreviewController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=test", "training.prescription.preview=true").run(ctx ->
                assertNotNull(ctx.getBean(PrescriptionPreviewController.class)));
    }

    @Test
    void checksSignedProfessionalIdentityAndSerializesAnExplicitInsufficiencyResponse() throws Exception {
        var repo = mock(com.aneto.registo_horas_service.planos.service.PlanoService.class);
        var storage = mock(com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage.class);
        var authorization = new TrainingExecutionAuthorization(repo, storage,
                new com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService());
        var service = mock(PrescriptionOrchestrator.class);
        when(service.generate(any())).thenReturn(new Prescription.Result("INSUFFICIENT_ELIGIBILITY", null, Map.of(),
                Map.of(), Map.of(), List.of(), List.of("INSUFFICIENT_ELIGIBLE_EXERCISES")));
        var principal = new SecurityContextHolderAwareRequestFilter();
        principal.afterPropertiesSet();
        var key = UUID.randomUUID().toString();
        var mvc = standaloneSetup(new PrescriptionPreviewController(service, authorization))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new GatewayAuthFilter(TrainingBearerTestSupport.identity(key)), principal).build();
        var endpoint = "/api/v1/planos/prescricao-inteligente/preview";
        var body = """
                {"protocolId":"nasm_estabilizacao","readiness":{"screening":"CLEARED","goal":"GENERAL_FITNESS",
                  "observedPreparation":["FOUNDATIONAL_CONTROL"],"capacity":"INDEPENDENT","recentSessions":[]},
                 "experience":"LOW","recovery":"NORMAL","equipment":[],"declaredConditions":[],
                 "availability":[{"day":"MONDAY","minutes":20},{"day":"WEDNESDAY","minutes":20}],
                 "requiredPatterns":[],"preferredIds":[],"latestTolerated":{},"observedPowerVariants":[]}
                """;
        try {
            mvc.perform(post(endpoint).header("Authorization", bearer(key, "USER")).contentType("application/json").content(body))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(service);
            mvc.perform(post(endpoint).header("Authorization", bearer(key, "ESPECIALISTA")).contentType("application/json").content(body))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INSUFFICIENT_ELIGIBILITY"))
                    .andExpect(jsonPath("$.issues[0]").value("INSUFFICIENT_ELIGIBLE_EXERCISES"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String bearer(String key, String role) {
        return "Bearer " + Jwts.builder().setSubject("synthetic-prescription-reviewer").claim("roles", List.of(role))
                .setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(key.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
