package com.aneto.registo_horas_service.faturas.envios;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/empresas/{empresa}/faturas")
@RequiredArgsConstructor
public class EnviosContabilistaController {
    private final ConfiguracaoContabilistaService config;
    private final EnvioContabilistaService envios;
    private final OutboxContabilistaService outbox;

    @GetMapping("/configuracao-envios")
    public ResponseEntity<ConfiguracaoContabilistaService.Area> configuracao(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
            @RequestParam(defaultValue = "0") int paginaAlteracoes) {
        return resposta(config.consultar(empresa, ator, paginaValida(paginaAlteracoes)));
    }

    @PutMapping("/configuracao-envios")
    public ResponseEntity<ConfiguracaoContabilistaService.Preferencias> configurar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                       @RequestBody ConfiguracaoContabilistaService.Preferencias pedido) {
        return resposta(config.configurar(empresa, ator, pedido));
    }

    @PostMapping("/destinatarios")
    public ResponseEntity<ConfiguracaoContabilistaService.Destinatario> adicionar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                                           @Valid @RequestBody ConfiguracaoContabilistaService.NovoDestinatario pedido) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(config.adicionar(empresa, ator, pedido));
    }

    public record Nome(String nome) {}

    @PatchMapping("/destinatarios/{id}")
    public ResponseEntity<Void> nome(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator, @RequestBody Nome nome) {
        config.atualizarNome(empresa, ator, id, nome.nome());
        return vazio();
    }

    @PostMapping("/destinatarios/{id}/principal")
    public ResponseEntity<Void> principal(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        config.tornarPrincipal(empresa, ator, id);
        return vazio();
    }

    @PostMapping("/destinatarios/{id}/verificacao")
    public ResponseEntity<Void> verificar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        config.verificarNovamente(empresa, ator, id);
        return vazio();
    }

    @DeleteMapping("/destinatarios/{id}")
    public ResponseEntity<Void> desativar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        config.desativar(empresa, ator, id);
        return vazio();
    }

    @GetMapping("/envios/destinatarios")
    public ResponseEntity<List<ConfiguracaoContabilistaService.Destinatario>> verificados(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator) {
        return resposta(config.verificados(empresa, ator));
    }

    @GetMapping("/envios")
    public ResponseEntity<List<EnvioContabilistaService.Historico>> historico(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
            @RequestParam(defaultValue = "0") int pagina) {
        return resposta(envios.historico(empresa, ator, paginaValida(pagina)));
    }

    @PostMapping("/envios/{id}/convites/{convite}/ligacao")
    public ResponseEntity<java.util.Map<String, String>> partilhar(@PathVariable UUID empresa, @PathVariable UUID id,
            @PathVariable UUID convite, @AuthenticationPrincipal UUID ator) {
        return resposta(java.util.Map.of("url", envios.ligacaoPartilha(empresa, ator, id, convite)));
    }

    @PostMapping("/envios/resumo")
    public ResponseEntity<EnvioContabilistaService.Resumo> resumo(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                                 @RequestBody EnvioContabilistaService.Pedido pedido) {
        return resposta(envios.antever(empresa, ator, pedido));
    }

    @PostMapping("/envios")
    public ResponseEntity<EnvioContabilistaService.Historico> enviar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                                      @RequestBody EnvioContabilistaService.Pedido pedido) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(envios.enviar(empresa, ator, pedido));
    }

    @PostMapping("/envios/{id}/aprovacao")
    public ResponseEntity<EnvioContabilistaService.Historico> aprovar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        return resposta(envios.aprovar(empresa, ator, id));
    }

    @PostMapping("/envios/{id}/reenvio")
    public ResponseEntity<EnvioContabilistaService.Historico> reenviar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        return resposta(envios.reenviar(empresa, ator, id));
    }

    @PostMapping("/envios/{id}/revogacao")
    public ResponseEntity<Void> revogar(@PathVariable UUID empresa, @PathVariable UUID id, @AuthenticationPrincipal UUID ator) {
        envios.revogar(empresa, ator, id);
        return vazio();
    }

    @PostMapping("/envios/{id}/convites/{convite}/reconciliacao")
    public ResponseEntity<Void> reconciliar(@PathVariable UUID empresa, @PathVariable UUID id, @PathVariable UUID convite,
                                            @AuthenticationPrincipal UUID ator, @RequestBody OutboxContabilistaService.Reconciliacao resultado) {
        outbox.reconciliar(empresa, id, convite, ator, resultado);
        return vazio();
    }

    private static int paginaValida(int pagina) {
        if (pagina < 0 || pagina > 10_000) {
            throw com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException.invalido("Página inválida.");
        }
        return pagina;
    }

    static <T> ResponseEntity<T> resposta(T valor) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(valor); }
    static ResponseEntity<Void> vazio() { return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build(); }
}
