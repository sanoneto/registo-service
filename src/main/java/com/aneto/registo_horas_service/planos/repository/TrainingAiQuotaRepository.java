package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.TrainingAiDailyQuota;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface TrainingAiQuotaRepository extends JpaRepository<TrainingAiDailyQuota, TrainingAiDailyQuota.Key> {
    @Modifying
    @Query(value = """
            INSERT INTO registos.training_ai_daily_quota AS current_quota(quota_day, quota_scope, attempts, tokens)
            SELECT :day, :scope, 1, :estimate
            WHERE :maxCalls >= 1 AND :estimate BETWEEN 1 AND :maxTokens
            ON CONFLICT (quota_day, quota_scope) DO UPDATE
              SET attempts = current_quota.attempts + 1, tokens = current_quota.tokens + EXCLUDED.tokens
              WHERE current_quota.attempts < :maxCalls
                AND current_quota.tokens <= :maxTokens - EXCLUDED.tokens
            """, nativeQuery = true)
    int reserve(@Param("day") LocalDate day, @Param("scope") String scope, @Param("estimate") int estimate,
                @Param("maxCalls") int maxCalls, @Param("maxTokens") int maxTokens);
}
