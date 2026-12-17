package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import com.aneto.registo_horas_service.faturas.dto.ImportacaoResponse;
import com.aneto.registo_horas_service.faturas.service.ArquivoFaturasService;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais.ModoExtracao;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/empresas/{empresa}/faturas/importacoes")
@RequiredArgsConstructor
public class ArquivoFaturasController {
    private final ArquivoFaturasService arquivo;

    @GetMapping
    public ResponseEntity<List<ImportacaoResponse>> recentes(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator) {
        return semCache(arquivo.recentes(empresa, ator));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoResponse> importar(@PathVariable UUID empresa, @AuthenticationPrincipal UUID ator,
                                                       @RequestPart("documentos") List<MultipartFile> documentos,
                                                       @RequestParam(required = false) String qr) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(arquivo.importar(empresa, ator, documentos, qr));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ImportacaoResponse> consultar(@PathVariable UUID empresa, @PathVariable UUID id,
                                                        @AuthenticationPrincipal UUID ator) {
        return semCache(arquivo.consultar(empresa, id, ator));
    }

    @PostMapping(value = "/{id}/retoma", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoResponse> retomar(@PathVariable UUID empresa, @PathVariable UUID id,
                                                      @AuthenticationPrincipal UUID ator,
                                                      @RequestPart(value = "documentos", required = false) List<MultipartFile> documentos) {
        return semCache(arquivo.retomar(empresa, id, ator, documentos));
    }

    @PostMapping("/{id}/confirmacao")
    public ResponseEntity<ImportacaoResponse> confirmar(@PathVariable UUID empresa, @PathVariable UUID id,
                                                        @AuthenticationPrincipal UUID ator, @RequestBody FaturaFiscal dados) {
        return semCache(arquivo.confirmar(empresa, id, ator, dados));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable UUID empresa, @PathVariable UUID id,
                                         @AuthenticationPrincipal UUID ator) {
        arquivo.eliminar(empresa, id, ator);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/{id}/extracao")
    public ResponseEntity<ImportacaoResponse> repetirExtracao(@PathVariable UUID empresa, @PathVariable UUID id,
                                                             @AuthenticationPrincipal UUID ator, @RequestParam ModoExtracao modo,
                                                             @RequestBody(required = false) RepetirExtracao pedido) {
        return semCache(arquivo.repetirExtracao(empresa, id, ator, modo, pedido == null ? null : pedido.qr()));
    }

    record RepetirExtracao(String qr) {}

    @PutMapping(value = "/{id}/documentos/{documento}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportacaoResponse> substituir(@PathVariable UUID empresa, @PathVariable UUID id,
                                                        @PathVariable UUID documento, @AuthenticationPrincipal UUID ator,
                                                        @RequestPart("documento") MultipartFile ficheiro,
                                                        @RequestParam(required = false) String qr) {
        return semCache(arquivo.substituir(empresa, id, documento, ator, ficheiro, qr));
    }

    @GetMapping("/{id}/documentos/{documento}/preview")
    public ResponseEntity<byte[]> previsualizar(@PathVariable UUID empresa, @PathVariable UUID id, @PathVariable UUID documento,
                                                 @AuthenticationPrincipal UUID ator, @RequestParam(defaultValue = "0") int pagina) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .body(arquivo.previsualizar(empresa, id, documento, ator, pagina));
    }

    @PostMapping("/{id}/documentos/{documento}/download")
    public ResponseEntity<Map<String, String>> download(@PathVariable UUID empresa, @PathVariable UUID id,
                                                         @PathVariable UUID documento, @AuthenticationPrincipal UUID ator) {
        return semCache(Map.of("url", arquivo.download(empresa, id, documento, ator).toString()));
    }

    private static <T> ResponseEntity<T> semCache(T resposta) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resposta);
    }
}
