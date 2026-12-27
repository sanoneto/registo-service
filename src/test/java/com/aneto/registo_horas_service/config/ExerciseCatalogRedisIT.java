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

    @Test
    void disconnectedCatalogSkipsWriteAndSecondRead() {
        var repository = org.mockito.Mockito.mock(ExerciseRepository.class);
        try (var ctx = context(repository, 1)) {
            var catalog = ctx.getBean(ExerciseCatalogCacheService.class);
            var cache = ctx.getBean(CacheManager.class).getCache(ExerciseCatalogCacheService.CACHE_NAME);
            assertThat(catalog.loadExerciseMap()).isEmpty();
            assertThat(catalog.loadExerciseMap()).isEmpty();
            verify(repository, times(2)).findAll();
            verify(cache, times(1)).get(SimpleKey.EMPTY);
            verify(cache, org.mockito.Mockito.never()).put(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        }
    }

    private AnnotationConfigApplicationContext context(ExerciseRepository repository) {
        return context(repository, Integer.getInteger("test.redis.port", 6379));
    }

    private AnnotationConfigApplicationContext context(ExerciseRepository repository, int port) {
        var context = new AnnotationConfigApplicationContext();
        context.register(CacheResilienceConfig.class, RedisCacheConfig.class, ExerciseCatalogCacheService.class);
        context.registerBean(ExerciseRepository.class, () -> repository);
        context.registerBean(LettuceConnectionFactory.class,
                () -> new LettuceConnectionFactory(new RedisStandaloneConfiguration(System.getProperty("test.redis.host", "redis"), port)));
        context.registerBean(CacheManager.class, () -> {
            var builder = RedisCacheManager.builder(context.getBean(LettuceConnectionFactory.class))
                    .cacheDefaults(context.getBean(RedisCacheConfig.class).cacheConfiguration());
            context.getBeansOfType(RedisCacheManagerBuilderCustomizer.class).values()
                    .forEach(customizer -> customizer.customize(builder));
            var manager = builder.build();
            if (port != 1) return manager;
            manager.afterPropertiesSet();
            var cache = org.mockito.Mockito.spy(manager.getCache(ExerciseCatalogCacheService.CACHE_NAME));
            var isolated = org.mockito.Mockito.mock(CacheManager.class);
            org.mockito.Mockito.when(isolated.getCache(ExerciseCatalogCacheService.CACHE_NAME)).thenReturn(cache);
            return isolated;
        });
        context.refresh();
        return context;
    }
}
