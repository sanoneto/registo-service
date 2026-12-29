package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.CachedExercise;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseCatalogCacheService {

    public static final String CACHE_NAME = "allExercises:v2";

    private final ExerciseRepository repository;

    @Cacheable(value = CACHE_NAME, condition = "@cacheResilienceConfig.catalogAvailable()",
            unless = "!@cacheResilienceConfig.catalogAvailable()")
    public Map<String, CachedExercise> loadExerciseMap() {
        log.info("Carregando dicionário de exercícios da BD (cache miss)...");
        return repository.findAll().stream().filter(e -> !e.isArchived())
                .collect(Collectors.toMap(
                        e -> e.getName().trim().toUpperCase(),
                        e -> new CachedExercise(
                                e.getName(),
                                e.getCategory(),
                                e.getSubcategory(),
                                e.getVideoUrl(),
                                e.getClinicalIndications()
                        ),
                        (existing, duplicate) -> existing
                ));
    }

    @CacheEvict(value = CACHE_NAME, allEntries = true)
    public void evictAllExercisesCache(String exerciseName) {
        log.info("Cache de exercícios invalidado (alteração em: {})", exerciseName);
    }
}