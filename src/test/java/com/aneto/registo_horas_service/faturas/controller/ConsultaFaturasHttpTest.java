package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.faturas.consulta.*;
import com.aneto.registo_horas_service.faturas.exception.ArquivoFaturasExceptionHandler;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import com.aneto.registo_horas_service.faturas.modelos.ExportacaoFaturas;
import com.aneto.registo_horas_service.faturas.service.ArquivoFaturasService;
import com.aneto.registo_horas_service.security.*;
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
import java.time.*;
import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(properties = "jwt.secret=" + ConsultaFaturasHttpTest.KEY)
@ContextConfiguration(classes = {ConsultaFaturasController.class, ExportacoesFaturasController.class,
        ArquivoFaturasExceptionHandler.class, GlobalExceptionHandler.class, SecurityConfig.class,
        GatewayAuthFilter.class, TrainingBearerIdentity.class})
class ConsultaFaturasHttpTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    private com.aneto.registo_horas_service.security.TrainingSessionLookup sessions;

    @org.junit.jupiter.api.BeforeEach
    void activeSession() {
        org.mockito.Mockito.when(sessions.resolve(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.of(new com.aneto.registo_horas_service.security.TrainingSessionLookup.Session(ator, "fixture", "ADMIN")));
    }

    static final String KEY = "chave-fixture-consulta-faturas-http-nao-usar";
    private final UUID ator = UUID.randomUUID();
    private final UUID empresa = UUID.randomUUID();
    private final String base = "/api/v1/empresas/" + empresa + "/faturas";
    @Autowired MockMvc mvc;
    @MockBean ConsultaFaturasService consulta;
    @MockBean ArquivoFaturasService arquivo;
    @MockBean ExportacoesService exportacoes;

    @Test
    void abreConsultaComPeriodoValidoEPaginacaoComIdentidadeDoToken() throws Exception {
        var resultado = new FaturaConsultada.Resultado(new FaturaConsultada.Pagina(List.of(), 0, 1, 15, 0),
                new FaturaConsultada.Totais(List.of(), List.of()));
        when(consulta.consultar(eq(empresa), eq(ator), argThat(f -> f.fim().equals(LocalDate.of(2024, 2, 29))
                        && "NC".equals(f.tipo())), eq(1), eq(15), eq(OrdemFaturas.TOTAL_DESC))).thenReturn(resultado);
        mvc.perform(get(base).param("inicio", "2024-02-01").param("fim", "2024-02-29").param("tipo", "NC")
                        .param("pagina", "1").param("tamanho", "15").param("ordem", "TOTAL_DESC")
                        .header("Authorization", bearer()).header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.pagina.pagina").value(1));
        mvc.perform(get(base + "/totais").param("inicio", "2023-02-29").param("fim", "2023-03-01")
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void exigeJwtAoCriarExportacaoERecusaDownloadSemAutorizacaoNaEmpresa() throws Exception {
        String pedido = """
                {"formato":"ZIP","filtro":{"inicio":"2024-02-01","fim":"2024-02-29"}}
                """;
        UUID lote = UUID.randomUUID();
        mvc.perform(post(base + "/exportacoes").contentType(MediaType.APPLICATION_JSON).content(pedido)
                        .header("X-User-Id", ator).header("X-User-Roles", "ROLE_ADMIN"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(exportacoes);

        when(exportacoes.criar(eq(empresa), eq(ator), argThat(p -> p.formato() == FormatoExportacao.ZIP)))
                .thenReturn(new ExportacoesService.Estado(lote, ator, FormatoExportacao.ZIP,
                        ExportacaoFaturas.Estado.PENDENTE, LocalDate.of(2024, 2, 1), LocalDate.of(2024, 2, 29), 1,
                        Instant.now(), null, null, null));
        mvc.perform(post(base + "/exportacoes").contentType(MediaType.APPLICATION_JSON).content(pedido).header("Authorization", bearer()))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.estado").value("PENDENTE"));
        when(exportacoes.download(empresa, lote, ator)).thenThrow(new AccessDeniedException("fixture"));
        mvc.perform(get(base + "/exportacoes/" + lote + "/download").header("Authorization", bearer()))
                .andExpect(status().isForbidden());
    }

    private String bearer() {
        return "Bearer " + Jwts.builder().setSubject("fixture").claim("userPublicId", ator.toString())
                .claim("roles", List.of("ADMIN")).setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(KEY.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
