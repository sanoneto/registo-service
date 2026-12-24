package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.TrainingAiDailyQuota;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface TrainingAiQuotaRepository extends JpaRepository<TrainingAiDailyQuota, TrainingAiDailyQuota.Key> {
    // Serialized by the fixed campaign row, held until commit in reserveFinancial.
    @Modifying
    @Query(value = """
            INSERT INTO registos.cert47_ai_attempt(command_id,input_cap,output_cap,reserved_nusd)
            SELECT :id,:input,:output,:cost
            WHERE (SELECT count(*) FROM registos.cert47_ai_attempt) < 3
              AND NOT EXISTS (SELECT 1 FROM registos.cert47_ai_attempt WHERE status='OVERRUN')
              AND (SELECT coalesce(sum(coalesce(actual_nusd,reserved_nusd)),0)
                    FROM registos.cert47_ai_attempt) + :cost <= 100000000
            ON CONFLICT DO NOTHING
            """,nativeQuery=true)
    int hold(@Param("id") java.util.UUID id,@Param("input") int input,@Param("output") int output,@Param("cost") long cost);

    @Modifying
    @Query(value = """
            UPDATE registos.cert47_ai_attempt SET status=CASE
              WHEN :usedIn > input_cap OR :usedOut > output_cap THEN 'OVERRUN' ELSE :state END,
              input_tokens=:usedIn, output_tokens=:usedOut, actual_nusd=:cost, latency_ms=:elapsed
            WHERE command_id=:id AND status IN ('RESERVED','UNKNOWN','TIMEOUT','FAILED') AND actual_nusd IS NULL
            """,nativeQuery=true)
    int settle(@Param("id") java.util.UUID id,@Param("state") String state,@Param("usedIn") Integer usedIn,
               @Param("usedOut") Integer usedOut,@Param("cost") Long cost,@Param("elapsed") long elapsed);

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
