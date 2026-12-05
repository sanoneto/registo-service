package com.aneto.registo_horas_service.registoHoras.controller;

import com.aneto.registo_horas_service.registoHoras.dto.response.SessaoCinemaDTO;
import com.aneto.registo_horas_service.registoHoras.service.impl.CinemaSessoesServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/cinema")
@RequiredArgsConstructor
public class CinemaSessoesController {

    private final CinemaSessoesServiceImpl cinemaSessoesService;

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/sessoes")
    public ResponseEntity<List<SessaoCinemaDTO>> getSessoes(
            @RequestParam String titulo,
            @RequestParam(required = false) String cidade
    ) {
        return ResponseEntity.ok(cinemaSessoesService.buscarSessoesPorFilme(titulo, cidade));
    }
}