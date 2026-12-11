package com.aneto.registo_horas_service.registoHoras.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.aneto.registo_horas_service.registoHoras.service.CinemaNosService;
import com.aneto.registo_horas_service.registoHoras.service.impl.CinemaSessoesServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class CinemaSessoesControllerTest {
    @Test
    void publicaCartazEHorariosPorIdentificador() throws Exception {
        var id = UUID.fromString("04e23cbd-07c4-4252-a3b0-1c64b4eb13ca");
        var horarios = new CinemaNosService.Horarios(
                Instant.parse("2026-12-11T12:00:00Z"),
                List.of(new CinemaNosService.Sessao("Cinemas NOS Alma Shopping", "Coimbra",
                        LocalDate.of(2026, 12, 11), "17:50", "Sala 8", "2d", "VO")));
        var service = new CinemaNosService(new ObjectMapper()) {
            @Override
            public List<Filme> cartaz() {
                return List.of(new Filme(id.toString(), "A Bola Negra",
                        "https://www.cinemas.nos.pt/filmes/a-bola-negra", ""));
            }

            @Override
            public Horarios horarios(UUID filmeId) {
                if (!id.equals(filmeId)) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
                return horarios;
            }
        };
        var mvc = standaloneSetup(new CinemaSessoesController(new CinemaSessoesServiceImpl(), service)).build();
        mvc.perform(get("/api/v1/cinema/nos/cartaz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()));
        mvc.perform(get("/api/v1/cinema/nos/horarios").param("filmeId", id.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessoes[0].cinema").value("Cinemas NOS Alma Shopping"))
                .andExpect(jsonPath("$.sessoes[0].hora").value("17:50"));
        mvc.perform(get("/api/v1/cinema/nos/horarios").param("filmeId", "invalido"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/cinema/nos/horarios").param("filmeId", "00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isBadGateway());
    }
}
