package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ExerciseVideoService {

    /**
     * Retorna a URL do vídeo (do Cache ou DB).
     */
    String getVideoUrl(String exerciseName);

    Optional<ExerciseCatalogItemDTO> getCatalogItem(long id);
    Optional<ExerciseCatalogItemDTO> getCatalogItem(String exactName);

    Map<String, List<String>> getExerciseDictionary(); // NOVO
    /**
     * Remove a entrada do Redis para garantir sincronização.
     */
    void evictCache(String exerciseName);

    /**
     * Gera uma URL de pesquisa caso o exercício não exista no banco.
     */
    String buildFallbackUrl(String name);

    List<ExerciseCatalogItemDTO> getExerciseCatalog();

    // ExerciseVideoService.java (interface) — novo método
    Map<String, Map<String, List<String>>> getExerciseDictionaryComSubcategoria();
}
