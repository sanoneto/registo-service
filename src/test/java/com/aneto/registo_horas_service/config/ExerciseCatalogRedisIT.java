package com.aneto.registo_horas_service.config;

import com.aneto.registo_horas_service.planos.dto.CachedExercise;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseCatalogCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "PROACT_TEST_REDIS", matches = "isolated")
class ExerciseCatalogRedisIT {
    @Test
    void versionedCatalogUsesTypedHitsAcrossContextsAndIgnoresLegacyEntries() {
        var repository = mock(ExerciseRepository.class);
        var exercise = mock(Exercises.class);
        when(exercise.getName()).thenReturn("Agachamento sintético");
        when(exercise.getCategory()).thenReturn("PERNAS");
        when(repository.findAll()).thenReturn(List.of(exercise));
        var expected = new CachedExercise("Agachamento sintético", "PERNAS", null, null, null);

        try (var first = context(repository)) {
            var cacheManager = first.getBean(CacheManager.class);
            var oldCache = cacheManager.getCache("allExercises");
            oldCache.put(SimpleKey.EMPTY, Map.of("LEGADO", expected));
            assertThat(((Map<?, ?>) oldCache.get(SimpleKey.EMPTY).get()).get("LEGADO")).isInstanceOf(Map.class);

            var catalog = first.getBean(ExerciseCatalogCacheService.class);
            assertThat(catalog.loadExerciseMap()).containsExactlyEntriesOf(Map.of("AGACHAMENTO SINTÉTICO", expected));
            assertThat(catalog.loadExerciseMap()).containsExactlyEntriesOf(Map.of("AGACHAMENTO SINTÉTICO", expected));
            verify(repository, times(1)).findAll();
        }

        try (var restarted = context(repository)) {
            var catalog = restarted.getBean(ExerciseCatalogCacheService.class);
            var cacheManager = restarted.getBean(CacheManager.class);
            try {
                assertThat(catalog.loadExerciseMap()).containsExactlyEntriesOf(Map.of("AGACHAMENTO SINTÉTICO", expected));
                verify(repository, times(1)).findAll();

                catalog.evictAllExercisesCache("Agachamento sintético");
                assertThat(cacheManager.getCache("allExercises").get(SimpleKey.EMPTY)).isNotNull();
                assertThat(catalog.loadExerciseMap()).containsExactlyEntriesOf(Map.of("AGACHAMENTO SINTÉTICO", expected));
                verify(repository, times(2)).findAll();
            } finally {
                cacheManager.getCache("allExercises").evict(SimpleKey.EMPTY);
                cacheManager.getCache(ExerciseCatalogCacheService.CACHE_NAME).evict(SimpleKey.EMPTY);
            }
        }
    }

    private AnnotationConfigApplicationContext context(ExerciseRepository repository) {
        var context = new AnnotationConfigApplicationContext();
        context.register(RedisCacheConfig.class, ExerciseCatalogCacheService.class);
        context.registerBean(ExerciseRepository.class, () -> repository);
        context.registerBean(LettuceConnectionFactory.class,
                () -> new LettuceConnectionFactory(new RedisStandaloneConfiguration("redis", 6379)));
        context.registerBean(CacheManager.class, () -> {
            var builder = RedisCacheManager.builder(context.getBean(LettuceConnectionFactory.class))
                    .cacheDefaults(context.getBean(RedisCacheConfig.class).cacheConfiguration());
            context.getBeansOfType(RedisCacheManagerBuilderCustomizer.class).values()
                    .forEach(customizer -> customizer.customize(builder));
            return builder.build();
        });
        context.refresh();
        return context;
    }
}
