package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.text.Normalizer;
import java.util.*;

@RestController
@RequestMapping({"/api/v1/planos/exercicios", "/api/planos/exercicios"})
@RequiredArgsConstructor
public class ExerciseCatalogController {

    private final ExerciseRepository exerciseRepository;
    private final ExerciseVideoService exerciseVideoService;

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
        if (norm.contains("mobilidade")) return "MOBILIDADE";
        if (norm.contains("triceps") || norm.contains("biceps") || norm.contains("antebraco") || norm.contains("braco")) {
            return "BRAÇOS";
        }
        if (norm.contains("peito") || norm.contains("peitoral")) return "PEITO";
        if (norm.contains("costas") || norm.contains("dorsal")) return "COSTAS";
        if (norm.contains("ombro") || norm.contains("deltoide")) return "OMBROS";
        if (norm.contains("perna") || norm.contains("quadriceps") || norm.contains("gluteo")
                || norm.contains("isquiotib") || norm.contains("gemeo") || norm.contains("adutor") || norm.contains("abdutor")) {
            return "PERNAS";
        }
        if (norm.contains("alongamento")) return "ALONGAMENTO";
        if (norm.contains("reabilitacao")) return "REABILITAÇÃO";
        if (norm.contains("finalizador")) return "FINALIZADOR";
        if (norm.contains("cardio")) return "CARDIO";
        if (norm.contains("core") || norm.contains("abdomen")) return "CORE";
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

    @GetMapping("/by-id/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<ExerciseCatalogItemDTO> getExercise(@PathVariable long id) {
        return ResponseEntity.of(exerciseVideoService.getCatalogItem(id));
    }

    @GetMapping("/catalog")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public List<ExerciseCatalogItemDTO> listExercises() {
        return exerciseVideoService.getExerciseCatalog();
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/alternativas")
    public ResponseEntity<List<ExerciseCatalogItemDTO>> getExerciseAlternatives(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String subcategory,
            @RequestParam(required = false) String excludeName,
            @RequestParam(required = false) Long excludeId,
            @RequestParam(defaultValue = "3") int limit
    ) {
        if (category == null || category.isBlank()) {
            return ResponseEntity.ok(List.of());
        }

        String nameToExclude = excludeId == null && excludeName != null ? excludeName : "";
        int targetCount = Math.max(1, Math.min(limit, 10));
        LinkedHashMap<Long, Exercises> picked = new LinkedHashMap<>();

        String trimmedCategory = category.trim();
        String normalizedCategory = normalizeCategoryForQuery(trimmedCategory);
        String effectiveSubcategory = inferSubcategoryFromRawCategory(trimmedCategory, subcategory);

        if (effectiveSubcategory != null && !effectiveSubcategory.isBlank()) {
            List<Exercises> subMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryAndSubcategoryExcludingName(normalizedCategory, effectiveSubcategory, nameToExclude)
            );
            if (subMatches.isEmpty() && !normalizedCategory.equalsIgnoreCase(trimmedCategory)) {
                subMatches = new ArrayList<>(
                        exerciseRepository.findByCategoryAndSubcategoryExcludingName(trimmedCategory, effectiveSubcategory, nameToExclude)
                );
            }
            Collections.shuffle(subMatches);
            for (Exercises ex : subMatches) {
                if (picked.size() >= targetCount) break;
                if (!ex.isArchived() && !Objects.equals(ex.getId(), excludeId)) picked.putIfAbsent(ex.getId(), ex);
            }
        }

        if (picked.size() < targetCount) {
            List<Exercises> catMatches = new ArrayList<>(
                    exerciseRepository.findByCategoryExcludingName(normalizedCategory, nameToExclude)
            );
            if (catMatches.isEmpty() && !normalizedCategory.equalsIgnoreCase(trimmedCategory)) {
                catMatches = new ArrayList<>(
                        exerciseRepository.findByCategoryExcludingName(trimmedCategory, nameToExclude)
                );
            }
            Collections.shuffle(catMatches);
            for (Exercises ex : catMatches) {
                if (picked.size() >= targetCount) break;
                if (!ex.isArchived() && !Objects.equals(ex.getId(), excludeId)) picked.putIfAbsent(ex.getId(), ex);
            }
        }

        List<ExerciseCatalogItemDTO> dtos = picked.values().stream()
                .map(e -> {
                    String mappedCat = normalizeCategoryForQuery(e.getCategory());
                    return exerciseVideoService.getCatalogItem(e.getId())
                            .map(item -> new ExerciseCatalogItemDTO(item.name(),
                                    mappedCat.isBlank() ? e.getCategory() : mappedCat, item.subcategory(),
                                    item.videoUrl(), item.clinicalIndications(), item.id(), item.videoState(), item.equipment()))
                            .orElseGet(() -> new ExerciseCatalogItemDTO(
                                    e.getName(), mappedCat, e.getSubcategory(), "", e.getClinicalIndications(), e.getId()));
                })
                .toList();

        return ResponseEntity.ok(dtos);
    }
}
