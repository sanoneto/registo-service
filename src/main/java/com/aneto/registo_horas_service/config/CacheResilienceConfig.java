package com.aneto.registo_horas_service.config;

import com.aneto.registo_horas_service.planos.service.ExerciseCatalogCacheService;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CacheResilienceConfig implements CachingConfigurer {

    private static final Logger logger = LoggerFactory.getLogger(CacheResilienceConfig.class);

    @Override
    public CacheErrorHandler errorHandler() {
        return new CustomCacheErrorHandler();
    }

    /**
     * Implementação customizada para garantir que a App não pare
     * se o Redis falhar em produção.
     */
    private volatile long retryAt = System.nanoTime();

    public boolean catalogAvailable() {
        return System.nanoTime() - retryAt >= 0;
    }

    private boolean pauseCatalog(RuntimeException failure, Cache cache) {
        if (!(failure instanceof RedisConnectionFailureException)
                || !ExerciseCatalogCacheService.CACHE_NAME.equals(cache.getName())) {
            return false;
        }
        retryAt = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        logger.warn("Redis indisponível no catálogo. Consulta direta à base de dados durante 30 segundos.");
        return true;
    }

    private class CustomCacheErrorHandler implements CacheErrorHandler {

        @Override
        public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
            if (pauseCatalog(e, cache)) return;
            logger.error("Erro ao buscar no Redis (Cache: {}): {}. Redirecionando para a Base de Dados.",
                    cache.getName(), e.getMessage());
        }

        @Override
        public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
            if (pauseCatalog(e, cache)) return;
            logger.error("Erro ao gravar no Redis (Cache: {}): {}.", cache.getName(), e.getMessage());
        }

        @Override
        public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
            logger.error("Erro ao limpar cache (Evict) no Redis: {}.", e.getMessage());
        }

        @Override
        public void handleCacheClearError(RuntimeException e, Cache cache) {
            logger.error("Erro ao limpar todo o cache (Clear) no Redis: {}.", e.getMessage());
        }
    }
}