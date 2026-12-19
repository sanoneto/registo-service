package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.envios.*;
import com.aneto.registo_horas_service.security.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.*;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(properties = "jwt.secret=" + EnviosContabilistaHttpTest.JWT)
@ContextConfiguration(classes = {EnviosContabilistaController.class, PortalContabilistaController.class,
        EmailContabilistaInternoController.class, EnviosExceptionHandler.class, SecurityConfig.class,
        GatewayAuthFilter.class, TrainingBearerIdentity.class, ProvasContabilista.class, EnviosContabilistaHttpTest.Config.class})
class EnviosContabilistaHttpTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    private com.aneto.registo_horas_service.security.TrainingSessionLookup sessions;

    @org.junit.jupiter.api.BeforeEach
    void activeSession() {
        org.mockito.Mockito.when(sessions.resolve(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.of(new com.aneto.registo_horas_service.security.TrainingSessionLookup.Session(utilizador, "fixture", "ADMIN")));
    }

    static final String JWT = "jwt-de-teste-sem-acesso-real-fase-quatro";
    static final String INTERNO = "chave-interna-de-teste-sem-acesso-real";
    private final UUID utilizador = UUID.randomUUID();
    private final UUID empresa = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @MockitoBean ConfiguracaoContabilistaService config;
    @MockitoBean EnvioContabilistaService envios;
    @MockitoBean OutboxContabilistaService outbox;
    @MockitoBean AcessoContabilistaService acesso;

    @Test
    void chamadaDiretaDoBackofficeExigeJwtEUsaIdentidadeVerificada() throws Exception {
        String path = "/api/v1/empresas/" + empresa + "/faturas/envios";
        mvc.perform(get(path).header("X-User-Id", utilizador)).andExpect(status().isUnauthorized());
        verifyNoInteractions(envios);
        String bearer = Jwts.builder().setSubject("fixture").claim("userPublicId", utilizador.toString())
                .claim("roles", List.of("ADMIN")).setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(JWT.getBytes(StandardCharsets.UTF_8))).compact();
        when(envios.historico(empresa, utilizador, 1)).thenReturn(List.of());
        mvc.perform(get(path).param("pagina", "1").header("Authorization", "Bearer " + bearer)
                .header("X-User-Id", UUID.randomUUID())).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(envios).historico(empresa, utilizador, 1);
        mvc.perform(get(path).param("pagina", "-1").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isBadRequest());
    }

    @Test
    void portalUsaTokenProprioECanalInternoExigeChave() throws Exception {
        String lote = "/api/v1/contabilista/lote";
        mvc.perform(get(lote).header("X-User-Id", utilizador)).andExpect(status().isUnauthorized());
        verifyNoInteractions(acesso);
        String sessao = "token-de-portal";
        when(acesso.lote(sessao)).thenReturn(new AcessoContabilistaService.Lote("Empresa sintética", null, null,
                0, Instant.now().plusSeconds(60), List.of(), List.of(), List.of()));
        mvc.perform(get(lote).header("Authorization", "Bearer " + sessao)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
        verify(acesso).lote(sessao);

        UUID id = UUID.randomUUID();
        String path = "/internal/faturas/email/" + id + "/reclamar";
        mvc.perform(post(path).header("X-User-Id", utilizador)).andExpect(status().isUnauthorized());
        verifyNoInteractions(outbox);
        when(outbox.reclamar(eq(id), any())).thenReturn(Optional.empty());
        mvc.perform(post(path).header(EmailContabilistaInternoController.CHAVE, INTERNO)).andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Configuration(proxyBeanMethods = false)
    static class Config {
        @Bean EnviosProperties propriedades() {
            return new EnviosProperties(false, "https://portal.example.invalid", "chave-de-provas-de-fixture-0123456789", INTERNO);
        }
    }
}
