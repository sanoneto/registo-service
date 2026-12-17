package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exportacao.FormatoExportacao;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contabilista")
@RequiredArgsConstructor
public class PortalContabilistaController {
    private final ConfiguracaoContabilistaService config;
    private final AcessoContabilistaService acesso;

    public record Prova(String token, String codigo) {
        @Override public String toString() { return "ProvaContabilista"; }
    }

    @PostMapping("/verificacao")
    public ResponseEntity<Void> verificar(@RequestBody Prova prova) {
        config.confirmarDestinatario(prova.token());
        return vazio();
    }

    @PostMapping("/desafio")
    public ResponseEntity<Void> desafio(@RequestBody Prova prova) {
        acesso.pedirCodigo(prova.token());
        return vazio();
    }

    @PostMapping("/sessao")
    public ResponseEntity<AcessoContabilistaService.Sessao> sessao(@RequestBody Prova prova) {
        return responder(acesso.confirmarCodigo(prova.token(), prova.codigo()));
    }

    @GetMapping("/lote")
    public ResponseEntity<AcessoContabilistaService.Lote> lote(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String sessao) {
        return responder(acesso.lote(bearer(sessao)));
    }

    @PostMapping("/relatorios/{formato}/download")
    public ResponseEntity<Map<String, String>> relatorio(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String sessao,
                                                        @PathVariable FormatoExportacao formato) {
        return responder(Map.of("url", acesso.relatorio(bearer(sessao), formato).toString()));
    }

    @PostMapping("/originais/{id}/download")
    public ResponseEntity<Map<String, String>> original(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String sessao,
                                                       @PathVariable UUID id) {
        return responder(Map.of("url", acesso.original(bearer(sessao), id).toString()));
    }

    private static String bearer(String valor) {
        if (valor == null || !valor.startsWith("Bearer ")) throw ProvasContabilista.recusado();
        return valor.substring(7);
    }

    private static <T> ResponseEntity<T> responder(T valor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").body(valor);
    }

    private static ResponseEntity<Void> vazio() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").build();
    }
}
