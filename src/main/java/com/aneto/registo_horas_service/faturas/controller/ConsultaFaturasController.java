package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.consulta.*;
import com.aneto.registo_horas_service.faturas.service.ArquivoFaturasService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

import static com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.*;

@RestController
@RequestMapping("/api/v1/empresas/{empresa}/faturas")
@RequiredArgsConstructor
public class ConsultaFaturasController {
    private final ConsultaFaturasService consulta;
    private final ArquivoFaturasService arquivo;

    @GetMapping
    public ResponseEntity<Resultado> listar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                            @ModelAttribute FiltroFaturas filtro, @RequestParam(defaultValue = "0") int pagina,
                                            @RequestParam(defaultValue = "20") int tamanho,
                                            @RequestParam(defaultValue = "DATA_DESC") OrdemFaturas ordem) {
        return semCache(consulta.consultar(empresa, ator, filtro, pagina, tamanho, ordem));
    }

    @GetMapping("/totais")
    public ResponseEntity<Totais> totais(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                         @ModelAttribute FiltroFaturas filtro) {
        return semCache(consulta.totais(empresa, ator, filtro));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Detalhe> detalhe(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        return semCache(consulta.detalhe(empresa, ator, id));
    }

    public record Categoria(String categoria) {}

    @PatchMapping("/{id}/categoria")
    public ResponseEntity<Linha> classificar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator,
                                             @RequestBody Categoria pedido) {
        return semCache(consulta.classificar(empresa, ator, id, pedido.categoria()));
    }

    @PostMapping("/{id}/documentos/{documento}/download")
    public ResponseEntity<Map<String, String>> original(@PathVariable UUID empresa, @PathVariable UUID id,
                                                        @PathVariable UUID documento, @AuthenticationPrincipal UUID ator) {
        var importacao = consulta.importacao(empresa, ator, id);
        return semCache(Map.of("url", arquivo.download(empresa, importacao, documento, ator).toString()));
    }

    static <T> ResponseEntity<T> semCache(T resposta) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resposta);
    }
}
