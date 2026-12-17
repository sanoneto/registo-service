package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.faturas.exception.EmpresaExceptionHandler;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import com.aneto.registo_horas_service.security.GatewayAuthFilter;
import com.aneto.registo_horas_service.security.SecurityConfig;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity;
import com.aneto.registo_horas_service.security.TrainingSessionLookup;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(properties = "jwt.secret=" + EmpresaHttpTest.KEY)
@ContextConfiguration(classes = {EmpresaController.class, EmpresaExceptionHandler.class, GlobalExceptionHandler.class,
        SecurityConfig.class, GatewayAuthFilter.class, TrainingBearerIdentity.class})
class EmpresaHttpTest {
    static final String KEY = "fixture-faturas-http-nao-utilizar-fora-teste";
    private static final String BASE = "/api/v1/empresas";
    private final UUID ator = UUID.randomUUID();
    private final UUID empresaId = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockBean EmpresaService service;
    @MockBean TrainingSessionLookup sessions;

    @Test
    void rejeitaIdentidadeForjadaTokenExpiradoAssinaturaInvalidaEContaSemPublicId() throws Exception {
        mvc.perform(get(BASE).header("X-User-Id", ator).header("X-User-Roles", "ROLE_ADMIN"))
                .andExpect(status().isUnauthorized());
        for (String token : List.of(
                token(KEY, Instant.now().minusSeconds(10), ator),
                token(KEY + "-errada", Instant.now().plusSeconds(120), ator),
                token(KEY, Instant.now().plusSeconds(120), null))) {
            mvc.perform(get(BASE + "/" + empresaId).header("Authorization", token))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service);
    }

    @Test
    void usaIdentidadeAssinadaEPropagaRecusaDeOutraEmpresa() throws Exception {
        when(service.listarEmpresas(ator)).thenReturn(List.of());
        when(service.consultarEmpresa(empresaId, ator)).thenThrow(new AccessDeniedException("fixture"));
        String token = token(KEY, Instant.now().plusSeconds(120), ator);
        sessaoAtiva(token);

        mvc.perform(get(BASE).header("Authorization", token).header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get(BASE + "/" + empresaId).header("Authorization", token))
                .andExpect(status().isForbidden());
        verify(service).listarEmpresas(ator);
    }

    @Test
    void rejeitaIdentificadorPapelDesconhecidoEPapelEmFalta() throws Exception {
        String token = token(KEY, Instant.now().plusSeconds(120), ator);
        sessaoAtiva(token);
        String membros = BASE + "/" + empresaId + "/membros/";
        mvc.perform(put(membros + "invalido").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"papel\":\"LEITOR\"}"))
                .andExpect(status().isBadRequest());
        for (String body : List.of("{\"papel\":\"INEXISTENTE\"}", "{\"papel\":0}", "{}")) {
            mvc.perform(put(membros + UUID.randomUUID()).header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void rejeitaSessaoRevogadaMesmoComAssinaturaValida() throws Exception {
        String token = token(KEY, Instant.now().plusSeconds(120), ator);
        when(sessions.resolve(token.substring(7))).thenReturn(Optional.empty());
        mvc.perform(get(BASE).header("Authorization", token)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    private void sessaoAtiva(String token) {
        when(sessions.resolve(token.substring(7)))
                .thenReturn(Optional.of(new TrainingSessionLookup.Session(ator, "fixture", "ADMIN")));
    }

    private String token(String key, Instant validade, UUID publicId) {
        return "Bearer " + Jwts.builder().setSubject(ator.toString())
                .claim("roles", List.of("ADMIN")).claim("userPublicId", publicId == null ? null : publicId.toString())
                .setExpiration(Date.from(validade))
                .signWith(Keys.hmacShaKeyFor(key.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
