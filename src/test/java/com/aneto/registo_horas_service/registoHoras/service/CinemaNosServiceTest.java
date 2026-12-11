package com.aneto.registo_horas_service.registoHoras.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinemaNosServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void leAcentosMesmoQuandoARespostaNaoFoiCodificadaEmUtf8() throws Exception {
        String json = "{\"name\":\"Amanhã\"}";
        for (Charset charset : new Charset[]{StandardCharsets.UTF_8, Charset.forName("windows-1252")}) {
            assertEquals("Amanhã", objectMapper.readTree(CinemaNosService.decodeJson(json.getBytes(charset)))
                    .path("name").asText());
        }
    }

    @Test
    void mantemDiaDaProgramacaoMesmoQuandoAReproducaoPassaDaMeiaNoite() throws Exception {
        var feed = objectMapper.readTree("""
                {"days":[{"theaters":[{"name":"Cinemas NOS Alma Shopping","theaterId":"alma","sessions":[
                  {"operationalDate":"2026-12-12Z","time":"17:50","description":"Sala 8","version":"VO"},
                  {"operationalDate":"2026-12-11Z","time":"00:10","description":"Sala 2","version":"VP"}
                ]}]}]}
                """);

        var sessoes = CinemaNosService.parseSessions(feed, Map.of("alma", "Coimbra"));

        assertEquals(2, sessoes.size());
        assertEquals(LocalDate.of(2026, 12, 11), sessoes.getFirst().data());
        assertEquals("00:10", sessoes.getFirst().hora());
        assertEquals("Coimbra", sessoes.getFirst().morada());
        assertEquals("VP", sessoes.getFirst().versao());
        assertEquals(LocalDate.of(2026, 12, 12), sessoes.getLast().data());
    }

    @Test
    void distingueCartazSemSessoesDeRespostaInvalida() throws Exception {
        assertTrue(CinemaNosService.parseSessions(objectMapper.readTree("{\"days\":[]}"), Map.of()).isEmpty());
        var invalido = objectMapper.readTree("{}");
        assertThrows(ResponseStatusException.class, () -> CinemaNosService.parseSessions(invalido, Map.of()));
    }
}
