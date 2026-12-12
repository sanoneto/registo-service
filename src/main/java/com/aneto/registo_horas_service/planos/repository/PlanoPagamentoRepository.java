package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PlanoPagamentoRepository extends JpaRepository<PlanoPagamento, Long> {

    @Query("SELECT COALESCE(SUM(p.aulasPack), 0) FROM PlanoPagamento p WHERE LOWER(TRIM(p.noSocio)) = LOWER(TRIM(:noSocio))")
    Integer sumAulasByNoSocio(@Param("noSocio") String noSocio);

    Optional<PlanoPagamento> findFirstByNoSocioOrderByIdDesc(@Param("noSocio") String noSocio);

    boolean existsByNoSocioAndDataPackAndPackNameIgnoreCase(String member, java.time.LocalDate date, String packName);
}
