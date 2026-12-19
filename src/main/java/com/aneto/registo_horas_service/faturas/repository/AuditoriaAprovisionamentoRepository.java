package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.AuditoriaAprovisionamento;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AuditoriaAprovisionamentoRepository extends Repository<AuditoriaAprovisionamento, Long> {
    Optional<AuditoriaAprovisionamento> findFirstByUtilizadorIdOrderByIdDesc(UUID utilizadorId);

    AuditoriaAprovisionamento save(AuditoriaAprovisionamento alteracao);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM auth.tb_users WHERE public_id = :conta)", nativeQuery = true)
    boolean existeConta(@Param("conta") UUID conta);

    // O bloqueio por conta serializa a primeira alteração e a criação de empresas com a revogação.
    @Query(value = """
            SELECT true FROM pg_advisory_xact_lock(hashtextextended(CAST(:conta AS text), 336113))
            """, nativeQuery = true)
    boolean bloquearConta(@Param("conta") UUID conta);
}
