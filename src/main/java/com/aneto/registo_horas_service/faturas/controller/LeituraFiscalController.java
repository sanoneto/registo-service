package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/empresas/leitura-fiscal")
@RequiredArgsConstructor
public class LeituraFiscalController {
    private final DocumentosFiscais leitura;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExtracaoFiscal> extrair(@RequestPart("documento") MultipartFile documento) {
        var ficheiros = leitura.inspecionar(leitura.lerUploads(List.of(documento), true));
        var extracao = leitura.extrair(new ExtracaoFiscal(List.of(), List.of()), ficheiros);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(extracao);
    }
}
