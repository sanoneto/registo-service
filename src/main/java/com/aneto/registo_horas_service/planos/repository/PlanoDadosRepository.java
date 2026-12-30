package com.aneto.registo_horas_service.planos.repository;


import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PlanoDadosRepository extends JpaRepository<PlanoDados, String> {
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM PlanoDados p WHERE p.link = :key")
    Optional<PlanoDados> findForExecution(@Param("key") String key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PlanoDados p WHERE p.link = :key")
    Optional<PlanoDados> findRequestForUpdate(@Param("key") String key);
}
