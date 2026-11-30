package com.aneto.registo_horas_service.controller;

import com.aneto.registo_horas_service.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.dto.response.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.models.Training.Exercises;
import com.aneto.registo_horas_service.repository.ExerciseRepository;
import com.aneto.registo_horas_service.service.ExerciseVideoService;
import com.aneto.registo_horas_service.service.PlanoService;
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

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/planos")
@RequiredArgsConstructor
public class PlanoController {

    private final PlanoService planoService;
    private final ExerciseRepository exerciseRepository;
    private final ExerciseVideoService exerciseVideoService;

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

    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('USER') or (hasRole('ESTAGIARIO') and #username == authentication.name)")
    @PostMapping
    public ResponseEntity<?> create(@RequestBody @Valid PlanoRequestDTO request) {
        planoService.createPlano(request);

        Map<String, String> ok = new HashMap<>();
        ok.put("status", "success");
        ok.put("message", "Plano criado");

        return ResponseEntity.status(HttpStatus.CREATED).body(ok);
    }

    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('USER') or (hasRole('ESTAGIARIO') and #username == authentication.name)")
    @GetMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> getPlanId(@PathVariable UUID id, Authentication authentication) {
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
            @PageableDefault(size = 8, sort = "nomeAluno") Pageable pageable,
            Authentication authentication) {

        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toCollection(ArrayList::new));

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