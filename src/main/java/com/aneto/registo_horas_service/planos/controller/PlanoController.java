package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping({"/api/v1/planos", "/api/planos"})
@RequiredArgsConstructor
@Slf4j
public class PlanoController {

    private final PlanoService planoService;

    private List<String> extractRoles(Authentication auth) {
        if (auth == null || auth.getAuthorities() == null) {
            return List.of();
        }
        List<String> roles = new ArrayList<>();
        for (GrantedAuthority authority : auth.getAuthorities()) {
            if (authority != null && authority.getAuthority() != null) {
                String raw = authority.getAuthority().trim();
                if (!raw.isBlank()) {
                    roles.add(raw);
                    if (!raw.startsWith("ROLE_")) {
                        roles.add("ROLE_" + raw);
                    }
                }
            }
        }
        return roles;
    }

    private String resolveCurrentUser(String xUserId, String xUserPublicId) {
        if (xUserId != null && !xUserId.isBlank()) {
            return xUserId.trim();
        }
        if (xUserPublicId != null && !xUserPublicId.isBlank()) {
            return xUserPublicId.trim();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping
    public ResponseEntity<Page<PlanoResponseDTO>> getPlanos(
            @RequestParam(required = false) String nomeAluno,
            @RequestParam(required = false, name = "estadoPlano") String estadoPlanoStr,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestHeader(value = "X-User-Id", required = false) String xUserId,
            @RequestHeader(value = "X-User-Public-Id", required = false) String xUserPublicId
    ) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String usernameLogado = resolveCurrentUser(xUserId, xUserPublicId);
        List<String> roles = extractRoles(auth);

        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id"));

        Page<PlanoResponseDTO> result = planoService.listAllOrName(
                nomeAluno,
                estadoPlanoStr,
                pageable,
                roles,
                usernameLogado
        );

        log.debug("[getPlanos] user='{}' | roles={} | total={}",
                usernameLogado, roles, result.getTotalElements());

        return ResponseEntity.ok(result);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> getPlanoById(@PathVariable UUID id) {
        return ResponseEntity.ok(planoService.getByPlanoById(id));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PutMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> updatePlano(
            @PathVariable String id,
            @RequestBody PlanoRequestDTO requestDTO
    ) {
        planoService.updatePlano(id, requestDTO);
        return ResponseEntity.ok(planoService.getByPlanoById(UUID.fromString(id)));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePlano(@PathVariable UUID id) {
        planoService.deletePlano(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PatchMapping("/{id}/atualizar-status")
    public ResponseEntity<PlanoResponseDTO> atualizarStatusPedido(
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "X-User-Id", required = false) String xUserId,
            @RequestHeader(value = "X-User-Public-Id", required = false) String xUserPublicId
    ) {
        String novoEstado = body != null ? body.get("estadoPedido") : null;
        String usernameLogado = resolveCurrentUser(xUserId, xUserPublicId);
        planoService.changeOfProgress(id, usernameLogado, novoEstado);
        return ResponseEntity.ok(planoService.getByPlanoById(UUID.fromString(id)));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PostMapping("/{id}/reativar")
    public ResponseEntity<PlanoResponseDTO> reativarPlano(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "1") int meses
    ) {
        return ResponseEntity.ok(planoService.reativarPlanoAposPagamento(id, meses));
    }
}