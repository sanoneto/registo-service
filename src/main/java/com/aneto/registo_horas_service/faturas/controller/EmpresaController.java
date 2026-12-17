package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.dto.EmpresaResponse;
import com.aneto.registo_horas_service.faturas.dto.MembroEmpresaResponse;
import com.aneto.registo_horas_service.faturas.dto.PapelEmpresaRequest;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/empresas")
@RequiredArgsConstructor
public class EmpresaController {
    private final EmpresaService service;

    @GetMapping
    public List<EmpresaResponse> listarEmpresas(@AuthenticationPrincipal UUID ator) {
        return service.listarEmpresas(ator);
    }

    @GetMapping("/{empresaId}")
    public EmpresaResponse consultarEmpresa(@PathVariable UUID empresaId, @AuthenticationPrincipal UUID ator) {
        return service.consultarEmpresa(empresaId, ator);
    }

    @GetMapping("/{empresaId}/membros")
    public List<MembroEmpresaResponse> listarMembros(@PathVariable UUID empresaId, @AuthenticationPrincipal UUID ator) {
        return service.listarMembros(empresaId, ator);
    }

    @PutMapping("/{empresaId}/membros/{userPublicId}")
    public MembroEmpresaResponse atribuirPapel(@PathVariable UUID empresaId, @PathVariable UUID userPublicId,
                                             @Valid @RequestBody PapelEmpresaRequest pedido,
                                             @AuthenticationPrincipal UUID ator) {
        return service.atribuirPapel(empresaId, ator, userPublicId, pedido.papel());
    }

    @DeleteMapping("/{empresaId}/membros/{userPublicId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revogarMembro(@PathVariable UUID empresaId, @PathVariable UUID userPublicId,
                             @AuthenticationPrincipal UUID ator) {
        service.revogarMembro(empresaId, ator, userPublicId);
    }
}
