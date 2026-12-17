package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import com.aneto.registo_horas_service.faturas.dto.ImportacaoResponse;
import com.aneto.registo_horas_service.faturas.exception.ArquivoFaturasExceptionHandler;
import com.aneto.registo_horas_service.faturas.modelos.ImportacaoFatura.Estado;
import com.aneto.registo_horas_service.faturas.service.ArquivoFaturasService;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais;
import com.aneto.registo_horas_service.security.GatewayAuthFilter;
import com.aneto.registo_horas_service.security.SecurityConfig;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(properties = "jwt.secret=" + ArquivoFaturasHttpTest.KEY)
@ContextConfiguration(classes = {ArquivoFaturasController.class, LeituraFiscalController.class, ArquivoFaturasExceptionHandler.class, GlobalExceptionHandler.class,
        SecurityConfig.class, GatewayAuthFilter.class, TrainingBearerIdentity.class})
class ArquivoFaturasHttpTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    private com.aneto.registo_horas_service.security.TrainingSessionLookup sessions;

    @org.junit.jupiter.api.BeforeEach
    void activeSession() {
        org.mockito.Mockito.when(sessions.resolve(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.of(new com.aneto.registo_horas_service.security.TrainingSessionLookup.Session(ator, "fixture", "ADMIN")));
    }

    static final String KEY = "chave-fixture-arquivo-faturas-http-nao-usar";
    private final UUID ator = UUID.randomUUID();
    private final UUID empresa = UUID.randomUUID();
    private final UUID importacao = UUID.randomUUID();
    private final String base = "/api/v1/empresas/" + empresa + "/faturas/importacoes";
    @Autowired MockMvc mvc;
    @MockBean ArquivoFaturasService arquivo;
    @MockBean DocumentosFiscais leitura;

    @Test
    void extraiSemEmpresaNemArquivoMasSoComJwtValido() throws Exception {
        String rota = "/api/v1/empresas/leitura-fiscal";
        var foto = new MockMultipartFile("documento", "fixture.pdf", "application/pdf", new byte[]{1, 2, 3});
        mvc.perform(multipart(rota).file(foto).header("X-User-Id", ator)).andExpect(status().isUnauthorized());
        verifyNoInteractions(leitura, arquivo);
        when(leitura.lerUploads(anyList(), eq(true))).thenReturn(List.of(new byte[]{1, 2, 3}));
        when(leitura.inspecionar(anyList())).thenReturn(List.of());
        when(leitura.extrair(any(), anyList())).thenReturn(new ExtracaoFiscal(List.of(), List.of("fixture")));
        mvc.perform(multipart(rota).file(foto).header("Authorization", bearer()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.avisos[0]").value("fixture"));
        verifyNoInteractions(arquivo);
    }

    @Test
    void autenticaOsUploadsDiretosEImpedeCacheDasRespostas() throws Exception {
        var ficheiro = new MockMultipartFile("documentos", "fixture.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(multipart(base).file(ficheiro).header("X-User-Id", ator))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(arquivo);

        var resposta = new ImportacaoResponse(importacao, Estado.EM_REVISAO, null, Instant.now(),
                new ExtracaoFiscal(List.of(), List.of()), List.of());
        when(arquivo.importar(eq(empresa), eq(ator), argThat(itens -> itens.size() == 2), eq("QR-sintetico"))).thenReturn(resposta);
        mvc.perform(multipart(base).file(ficheiro).file(ficheiro).param("qr", "QR-sintetico").header("Authorization", bearer()))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.estado").value("EM_REVISAO"));
    }

    @Test
    void propagaRecusaDeEmpresaDiferenteNoAcessoAoOriginal() throws Exception {
        UUID documento = UUID.randomUUID();
        when(arquivo.download(empresa, importacao, documento, ator)).thenThrow(new AccessDeniedException("fixture"));
        mvc.perform(post(base + "/" + importacao + "/documentos/" + documento + "/download").header("Authorization", bearer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void exigeJwtParaEliminarEParaSubstituirDocumento() throws Exception {
        UUID documento = UUID.randomUUID();
        String caminho = base + "/" + importacao;
        var foto = new MockMultipartFile("documento", "fixture.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(delete(caminho).header("X-User-Id", ator)).andExpect(status().isUnauthorized());
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, caminho + "/documentos/" + documento).file(foto))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(arquivo);
        mvc.perform(delete(caminho).header("Authorization", bearer()))
                .andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
        verify(arquivo).eliminar(empresa, importacao, ator);
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, caminho + "/documentos/" + documento)
                        .file(foto).header("Authorization", bearer()))
                .andExpect(status().isOk());
        verify(arquivo).substituir(eq(empresa), eq(importacao), eq(documento), eq(ator), any(), isNull());
    }

    private String bearer() {
        return "Bearer " + Jwts.builder().setSubject("fixture").claim("userPublicId", ator.toString())
                .claim("roles", List.of("ADMIN")).setExpiration(Date.from(Instant.now().plusSeconds(120)))
                .signWith(Keys.hmacShaKeyFor(KEY.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
