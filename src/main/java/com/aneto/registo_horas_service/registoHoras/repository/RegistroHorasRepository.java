package com.aneto.registo_horas_service.registoHoras.repository;

import com.aneto.registo_horas_service.registoHoras.dto.response.MonthlySummary;
import com.aneto.registo_horas_service.registoHoras.models.RegistosHoras;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
@Repository
public interface RegistroHorasRepository extends JpaRepository<RegistosHoras, Long> {

    @Query(value = "SELECT ROUND(CAST(SUM(r.horas_trabalhadas) AS NUMERIC), 1) " +
            "FROM registos.registos_horas r " +
            "WHERE 1=1 " +
            // Ajuste o placeholder do parâmetro para :projectName se você estiver usando @Param
            "AND (:projectName IS NULL OR :projectName = 'all' OR r.project_name = :projectName)",
            nativeQuery = true)
    Optional<Double> findSumHorasTrabalhadasByProjectName(
            @Param("projectName") String projectName
    );

    // 4. Nativa: Injetada do YAML (monthly-summary-by-user)
    @Query(
            value = "${app.queries.monthly-summary-by-user}",
            nativeQuery = true
    )
    List<MonthlySummary> findMonthlySummaryByUsername(@Param("username") String username);

    // Métodos Spring Data JPA (Mantidos)
    List<RegistosHoras> findByUserName(String estagiarioUsername);

    Page<RegistosHoras> findByUserNameAndProjectName(String name, String projectName, Pageable pageable);
    Page<RegistosHoras> findByUserName(String name, Pageable pageable);

    Page<RegistosHoras> findByProjectName(String projectName, Pageable pageable);

    Optional<RegistosHoras> findByPublicId(UUID attr0);
}