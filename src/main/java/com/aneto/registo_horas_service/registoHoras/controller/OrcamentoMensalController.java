package com.aneto.registo_horas_service.registoHoras.controller;

import java.security.Principal;
import java.util.Map;
import java.util.List;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.security.access.prepost.PreAuthorize;
import com.aneto.registo_horas_service.registoHoras.service.OrcamentoMensalService.Rule;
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

        if(payload.containsKey("restoreFrom"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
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

    @PutMapping("/{mesReferencia}/versoes/{id}")
    public Map<String,Object> restore(@PathVariable String mesReferencia, @PathVariable java.util.UUID id,
            Authentication auth, @RequestBody Map<String,Object> payload) {
        validarMesReferencia(mesReferencia);
        if (!id.toString().equals(payload.get("restoreFrom")))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return service.upsertPorMes(resolveUserPublicId(auth,null),mesReferencia,payload);
    }

    @GetMapping("/{mesReferencia}/versoes")
    public List<Object> history(@PathVariable String mesReferencia, Authentication auth,
            @RequestParam(defaultValue="0") int start) {
        return service.history(resolveUserPublicId(auth,null),mesReferencia,start);
    }

    @GetMapping("/preferencias/nif")
    public List<Object> preferences(Authentication auth) {
        return service.preferences(resolveUserPublicId(auth,null));
    }

    @PutMapping("/preferencias/nif")
    public List<Object> prefer(Authentication auth, @RequestBody List<Rule> rules) {
        return service.prefer(resolveUserPublicId(auth,null),rules);
    }

    @GetMapping("/catalogo/nif")
    public List<Object> catalogue(Authentication auth) {
        resolveUserPublicId(auth,null);
        return service.catalogue(false);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/catalogo/gestao")
    public List<Object> administration(Authentication auth) {
        requireAdmin(auth);
        return service.catalogue(true);
    }

    private void requireAdmin(Authentication auth) {
        if(auth==null || !auth.isAuthenticated() || auth.getAuthorities().stream()
            .noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/catalogo/gestao")
    public ResponseEntity<Void> publish(Authentication auth, @RequestBody Rule rule) {
        requireAdmin(auth);
        service.publish(resolveUserPublicId(auth,null),rule);
        return ResponseEntity.noContent().build();
    }

}
