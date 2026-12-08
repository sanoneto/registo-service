package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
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

import java.text.Normalizer;
import java.util.*;

@RestController
@RequestMapping({"/api/v1/planos", "/api/planos"})
@RequiredArgsConstructor
@Slf4j
public class PlanoController {

    private final ExerciseRepository exerciseRepository;
    private final ExerciseVideoService exerciseVideoService;
    private final PlanoService planoService;

    private String normalizeKey(String value) {
        if (value == null) return "";
        String decomposed = Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    private String normalizeCategoryForQuery(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return "";
        }
        String norm = normalizeKey(rawCategory);
        if (norm.contains("mobilidade")) {
            return "MOBILIDADE";
        }
        if (norm.contains("triceps") || norm.contains("biceps") || norm.contains("antebraco") || norm.contains("braco")) {
            return "BRAÇOS";
        }
        if (norm.contains("peito") || norm.contains("peitoral")) {
            return "PEITO";
        }
        if (norm.contains("costas") || norm.contains("dorsal")) {
            return "COSTAS";
        }
        if (norm.contains("ombro") || norm.contains("deltoide")) {
            return "OMBROS";
        }
        if (norm.contains("perna") || norm.contains("quadriceps") || norm.contains("gluteo")
                || norm.contains("isquiotib") || norm.contains("gemeo") || norm.contains("adutor") || norm.contains("abdutor")) {
            return "PERNAS";
        }
        if (norm.contains("alongamento")) {
            return "ALONGAMENTO";
        }
        if (norm.contains("reabilitacao")) {
            return "REABILITAÇÃO";
        }
        if (norm.contains("finalizador")) {
            return "FINALIZADOR";
        }
        if (norm.contains("cardio")) {
            return "CARDIO";
        }
        if (norm.contains("core") || norm.contains("abdomen")) {
            return "CORE";
        }
        return rawCategory.trim();
    }

    private String inferSubcategoryFromRawCategory(String rawCategory, String currentSubcategory) {
        String candidate = (currentSubcategory != null && !currentSubcategory.isBlank())
                ? currentSubcategory.trim()
                : rawCategory;
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        String norm = normalizeKey(candidate);
        if (norm.contains("triceps")) return "TRICEPS";
        if (norm.contains("biceps")) return "BICEPS";
        if (norm.contains("antebraco")) return "ANTEBRAÇO";
        return (currentSubcategory != null && !currentSubcategory.isBlank()) ? currentSubcategory.trim() : null;
    }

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

        String trimmedCategory = category.trim();
        String normalizedCategory = normalizeCategoryForQuery(trimmedCategory);
        String effectiveSubcategory = inferSubcategoryFromRawCategory(trimmedCategory, subcategory);

        if (effectiveSubcategory != null && !effectiveSubcategory.isBlank()) {
            List<Exercises> subMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryAndSubcategoryExcludingName(normalizedCategory, effectiveSubcategory, excludeName)
            );
            if (subMatches.isEmpty() && !normalizedCategory.equalsIgnoreCase(trimmedCategory)) {
                subMatches = new ArrayList<>(
                        exerciseRepository.findByCategoryAndSubcategoryExcludingName(trimmedCategory, effectiveSubcategory, excludeName)
                );
            }
            Collections.shuffle(subMatches);
            for (Exercises ex : subMatches) {
                if (picked.size() >= targetCount) break;
                picked.putIfAbsent(ex.getName().trim().toLowerCase(Locale.ROOT), ex);
            }
        }

        if (picked.size() < targetCount) {
            List<Exercises> catMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryExcludingName(normalizedCategory, excludeName)
            );
            if (catMatches.isEmpty() && !normalizedCategory.equalsIgnoreCase(trimmedCategory)) {
                catMatches = new ArrayList<>(
                        exerciseRepository.findByCategoryExcludingName(trimmedCategory, excludeName)
                );
            }
            Collections.shuffle(catMatches);
            for (Exercises ex : catMatches) {
                if (picked.size() >= targetCount) break;
                picked.putIfAbsent(ex.getName().trim().toLowerCase(Locale.ROOT), ex);
            }
        }

        List<ExerciseCatalogItemDTO> dtos = picked.values().stream()
                .map(e -> {
                    String mappedCat = normalizeCategoryForQuery(e.getCategory());
                    return new ExerciseCatalogItemDTO(
                            e.getName(),
                            mappedCat.isBlank() ? e.getCategory() : mappedCat,
                            e.getSubcategory(),
                            exerciseVideoService.getVideoUrl(e.getName()),
                            e.getClinicalIndications()
                    );
                })
                .toList();

        return ResponseEntity.ok(dtos);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping
    public ResponseEntity<Page<PlanoResponseDTO>> getPlanos(
            @RequestParam(required = false) String nomeAluno,
            @RequestParam(required = false, name = "estadoPlano") String estadoPlanoStr,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestHeader(value = "X-User-Id", required = false) String xUserId
    ) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String usernameLogado = (xUserId != null && !xUserId.isBlank())
                ? xUserId.trim()
                : (auth != null ? auth.getName() : null);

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
}