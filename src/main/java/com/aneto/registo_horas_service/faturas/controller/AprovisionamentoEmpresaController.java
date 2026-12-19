package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.dto.CriarEmpresaRequest;
import com.aneto.registo_horas_service.faturas.dto.EmpresaResponse;
import com.aneto.registo_horas_service.faturas.service.AprovisionamentoEmpresaService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/empresas")
@RequiredArgsConstructor
public class AprovisionamentoEmpresaController {
    private final AprovisionamentoEmpresaService service;

    @GetMapping("/aprovisionamento")
    public ResponseEntity<Capacidade> capacidade(@AuthenticationPrincipal UUID ator) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Capacidade(service.permitido(ator)));
    }

    @GetMapping("/aprovisionamento/{conta}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Capacidade> consultarAutorizacao(@PathVariable UUID conta) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Capacidade(service.consultarAutorizacao(conta)));
    }

    @PutMapping("/aprovisionamento/{conta}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Capacidade> alterarAutorizacao(@AuthenticationPrincipal UUID ator, @PathVariable UUID conta,
                                                        @Valid @RequestBody AlterarAutorizacao pedido) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Capacidade(service.alterarAutorizacao(ator, conta, pedido.permitido())));
    }

    @PostMapping
    public ResponseEntity<EmpresaResponse> criar(@AuthenticationPrincipal UUID ator,
                                                @Valid @RequestBody CriarEmpresaRequest pedido) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.criar(ator, pedido));
    }

    public record Capacidade(boolean permitido) {}
    public record AlterarAutorizacao(@NotNull Boolean permitido) {}
}
