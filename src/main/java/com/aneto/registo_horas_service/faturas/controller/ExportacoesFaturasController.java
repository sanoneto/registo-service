package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.exportacao.ExportacoesService;
import com.aneto.registo_horas_service.faturas.exportacao.PedidoExportacao;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/empresas/{empresa}/faturas/exportacoes")
@RequiredArgsConstructor
public class ExportacoesFaturasController {
    private final ExportacoesService exportacoes;

    @PostMapping
    public ResponseEntity<ExportacoesService.Estado> criar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                          @RequestBody PedidoExportacao pedido) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
                .body(exportacoes.criar(empresa, ator, pedido));
    }

    @GetMapping
    public ResponseEntity<List<ExportacoesService.Estado>> listar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator) {
        return ConsultaFaturasController.semCache(exportacoes.recentes(empresa, ator));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ExportacoesService.Estado> estado(@PathVariable UUID empresa, @PathVariable UUID id,
                                                            @AuthenticationPrincipal UUID ator) {
        return ConsultaFaturasController.semCache(exportacoes.consultar(empresa, id, ator));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Map<String, String>> download(@PathVariable UUID empresa, @PathVariable UUID id,
                                                       @AuthenticationPrincipal UUID ator) {
        return ConsultaFaturasController.semCache(Map.of("url", exportacoes.download(empresa, id, ator).toString()));
    }
}
