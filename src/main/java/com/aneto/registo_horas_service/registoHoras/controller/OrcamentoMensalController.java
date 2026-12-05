package com.aneto.registo_horas_service.registoHoras.controller;

import java.security.Principal;
import java.util.Map;
import java.util.regex.Pattern;

import com.aneto.registo_horas_service.registoHoras.service.OrcamentoMensalService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/orcamento")
public class OrcamentoMensalController {

    private static final Pattern MES_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final OrcamentoMensalService service;

    public OrcamentoMensalController(OrcamentoMensalService service) {
        this.service = service;
    }

    @GetMapping("/{mesReferencia}")
    public ResponseEntity<?> getPorMes(
            @PathVariable String mesReferencia,
            Authentication authentication,
            Principal principal
    ) {
        validarMesReferencia(mesReferencia);
        String userPublicId = resolveUserPublicId(authentication, principal);

        return service.obterPorMes(userPublicId, mesReferencia)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{mesReferencia}")
    public ResponseEntity<?> putPorMes(
            @PathVariable String mesReferencia,
            @RequestBody Map<String, Object> payload,
            Authentication authentication,
            Principal principal
    ) {
        validarMesReferencia(mesReferencia);
        String userPublicId = resolveUserPublicId(authentication, principal);

        Map<String, Object> saved = service.upsertPorMes(userPublicId, mesReferencia, payload);
        return ResponseEntity.ok(saved);
    }

    private void validarMesReferencia(String mesReferencia) {
        if (mesReferencia == null || !MES_PATTERN.matcher(mesReferencia).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "mesReferencia inválido. Use o formato YYYY-MM."
            );
        }
    }

    private String resolveUserPublicId(Authentication authentication, Principal principal) {
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getName() != null
                && !authentication.getName().isBlank()) {
            return authentication.getName().trim();
        }
        if (principal != null && principal.getName() != null && !principal.getName().isBlank()) {
            return principal.getName().trim();
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Utilizador não autenticado.");
    }
}