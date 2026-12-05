package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.registoHoras.service.impl.SubscriptionPackageValidator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/planos")
@RequiredArgsConstructor
public class PlanoController {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", Pattern.CASE_INSENSITIVE);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final PlanoService planoService;
    private final ExerciseRepository exerciseRepository;
    private final ExerciseVideoService exerciseVideoService;
    private final SubscriptionPackageValidator subscriptionPackageValidator;

    private boolean hasPrivilegedRole(Authentication authentication) {
        if (authentication == null) return false;
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(auth -> "ROLE_ADMIN".equals(auth) || "ROLE_ESPECIALISTA".equals(auth));
    }

    private boolean isPlanoFechado(PlanoResponseDTO plano) {
        return "FECHADO".equalsIgnoreCase(plano.getEstadoPlano())
                || "FECHADO".equalsIgnoreCase(plano.getEstadoPedido());
    }

    private List<String> extractRoles(Authentication authentication) {
        if (authentication == null) return List.of();
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private String extractUuidFromJwtPayload(String authHeader) {
        if (authHeader == null || authHeader.isBlank()) return null;
        String raw = authHeader.trim();
        if (raw.toLowerCase(Locale.ROOT).startsWith("bearer ")) {
            raw = raw.substring(7).trim();
        }
        String[] parts = raw.split("\\.");
        if (parts.length != 3) return null;

        try {
            byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
            String json = new String(decoded, StandardCharsets.UTF_8);
            Map<String, Object> claims = OBJECT_MAPPER.readValue(json, new TypeReference<>() {});
            for (String key : List.of("userPublicId", "publicId", "userId", "sub")) {
                Object val = claims.get(key);
                if (val != null) {
                    String candidate = String.valueOf(val).trim();
                    if (UUID_PATTERN.matcher(candidate).matches()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String resolveUserPublicId(Authentication authentication, String headerPublicId, String authHeader) {
        if (headerPublicId != null && !headerPublicId.isBlank()) {
            String trimmed = headerPublicId.trim();
            if (UUID_PATTERN.matcher(trimmed).matches()) {
                return trimmed;
            }
        }

        String fromJwt = extractUuidFromJwtPayload(authHeader);
        if (fromJwt != null) {
            return fromJwt;
        }

        if (authentication != null && authentication.getName() != null && !authentication.getName().isBlank()) {
            return planoService.resolveUserPublicIdByUsername(authentication.getName().trim()).orElse(null);
        }

        return null;
    }

    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('USER') or (hasRole('ESTAGIARIO') and #username == authentication.name)")
    @PostMapping
    public ResponseEntity<?> create(
            @RequestBody @Valid PlanoRequestDTO request,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-User-Public-Id", required = false) String userPublicIdHeader,
            Authentication authentication
    ) {
        String userPublicId = resolveUserPublicId(authentication, userPublicIdHeader, authHeader);
        subscriptionPackageValidator.requirePlanosTreinosAccess(
                userPublicId,
                authHeader,
                extractRoles(authentication)
        );

        planoService.createPlano(request);

        Map<String, String> ok = new HashMap<>();
        ok.put("status", "success");
        ok.put("message", "Plano criado");

        return ResponseEntity.status(HttpStatus.CREATED).body(ok);
    }

    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('USER') or (hasRole('ESTAGIARIO') and #username == authentication.name)")
    @GetMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> getPlanId(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-User-Public-Id", required = false) String userPublicIdHeader,
            Authentication authentication
    ) {
        String userPublicId = resolveUserPublicId(authentication, userPublicIdHeader, authHeader);
        subscriptionPackageValidator.requirePlanosTreinosAccess(
                userPublicId,
                authHeader,
                extractRoles(authentication)
        );

        PlanoResponseDTO response = planoService.getByPlanoById(id);
        if (isPlanoFechado(response) && !hasPrivilegedRole(authentication)) {
            throw new AccessDeniedException("Plano fechado. Apenas ESPECIALISTA ou ADMIN pode abrir.");
        }
        return ResponseEntity.ok(response);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PostMapping("/{id}/reativar")
    public ResponseEntity<PlanoResponseDTO> reativarPlano(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "1") int meses) {
        PlanoResponseDTO atualizado = planoService.reativarPlanoAposPagamento(id, meses);
        return ResponseEntity.ok(atualizado);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePlan(@PathVariable UUID id) {
        planoService.deletePlano(id);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO','USER')")
    @GetMapping
    public ResponseEntity<Page<PlanoResponseDTO>> listarPlanos(
            @RequestParam(required = false) String nomeAluno,
            @RequestParam(required = false) String estadoPlano,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-User-Public-Id", required = false) String userPublicIdHeader,
            @PageableDefault(size = 8, sort = "nomeAluno") Pageable pageable,
            Authentication authentication) {

        List<String> roles = extractRoles(authentication);
        String userPublicId = resolveUserPublicId(authentication, userPublicIdHeader, authHeader);
        subscriptionPackageValidator.requirePlanosTreinosAccess(userPublicId, authHeader, roles);

        String username = authentication.getName();

        Page<PlanoResponseDTO> lista = planoService.listAllOrName(nomeAluno, estadoPlano, pageable, roles, username);

        return ResponseEntity.ok(lista);
    }

    @PatchMapping("/{id}/atualizar-status")
    public ResponseEntity<?> updateStatusParaProcessando(
            @RequestHeader(value = "Authorization", required = false) String token,
            @RequestBody Map<String, String> body,
            @PathVariable String id,
            Authentication authentication) {
        try {
            String estadoPedido = body.get("estadoPedido");

            List<String> roles = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .toList();
            String username = authentication.getName();

            planoService.changeOfProgress(id, username, estadoPedido);

            return ResponseEntity.ok(Map.of(
                    "message", "Plano atualizado para processamento",
                    "status", estadoPedido
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/exercicios/alternativas")
    public ResponseEntity<List<ExerciseCatalogItemDTO>> getExerciseAlternatives(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String subcategory,
            @RequestParam(required = false) String excludeName,
            @RequestParam(defaultValue = "3") int limit
    ) {
        if (category == null || category.isBlank()) {
            return ResponseEntity.ok(List.of());
        }

        int targetCount = Math.max(1, Math.min(limit, 10));
        LinkedHashMap<String, Exercises> picked = new LinkedHashMap<>();

        if (subcategory != null && !subcategory.isBlank()) {
            List<Exercises> subMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryAndSubcategoryExcludingName(category, subcategory, excludeName)
            );
            Collections.shuffle(subMatches);
            for (Exercises ex : subMatches) {
                if (picked.size() >= targetCount) break;
                picked.putIfAbsent(ex.getName().trim().toLowerCase(), ex);
            }
        }

        if (picked.size() < targetCount) {
            List<Exercises> catMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryExcludingName(category, excludeName)
            );
            Collections.shuffle(catMatches);
            for (Exercises ex : catMatches) {
                if (picked.size() >= targetCount) break;
                picked.putIfAbsent(ex.getName().trim().toLowerCase(), ex);
            }
        }

        List<ExerciseCatalogItemDTO> dtos = picked.values().stream()
                .map(e -> new ExerciseCatalogItemDTO(
                        e.getName(),
                        e.getCategory(),
                        e.getSubcategory(),
                        exerciseVideoService.getVideoUrl(e.getName()),
                        e.getClinicalIndications()
                ))
                .toList();

        return ResponseEntity.ok(dtos);
    }
}