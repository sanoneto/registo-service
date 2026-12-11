package com.aneto.registo_horas_service.registoHoras.controller;

import com.aneto.registo_horas_service.registoHoras.dto.response.SessaoCinemaDTO;
import com.aneto.registo_horas_service.registoHoras.service.CinemaNosService;
import com.aneto.registo_horas_service.registoHoras.service.impl.CinemaSessoesServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cinema")
@RequiredArgsConstructor
public class CinemaSessoesController {

    private final CinemaSessoesServiceImpl cinemaSessoesService;
    private final CinemaNosService cinemaNosService;

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/nos/cartaz")
    public List<CinemaNosService.Filme> getCartazNos() {
        return cinemaNosService.cartaz();
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/nos/horarios")
    public CinemaNosService.Horarios getHorariosNos(@RequestParam UUID filmeId) {
        return cinemaNosService.horarios(filmeId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleSourceError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(error.getBody());
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/sessoes")
    public ResponseEntity<List<SessaoCinemaDTO>> getSessoes(
            @RequestParam String titulo,
            @RequestParam(required = false) String cidade
    ) {
        return ResponseEntity.ok(cinemaSessoesService.buscarSessoesPorFilme(titulo, cidade));
    }
}
