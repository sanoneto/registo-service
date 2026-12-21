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
    // Serialize writes per verified owner, including concurrent browser tabs.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(:owner,0))", nativeQuery=true)
    int lockOwner(@Param("owner") String owner);

    @Query("""
        select count(r) from RegistosHoras r where r.userName=:owner and r.projectName=:project
        and r.dataRegisto=:day and r.horaEntrada=:start and r.horaSaida=:end
        and (:excluded is null or r.publicId<>:excluded)
        """)
    long duplicates(@Param("owner") String owner, @Param("project") String project,
            @Param("day") java.time.LocalDate day, @Param("start") java.time.LocalTime start,
            @Param("end") java.time.LocalTime end, @Param("excluded") UUID excluded);


    @Query(value = "SELECT ROUND(CAST(SUM(r.horas_trabalhadas) AS NUMERIC), 1) " +
            "FROM registos.registos_horas r " +
             "WHERE (:owner = 'all' OR r.username = :owner) " +
            // Ajuste o placeholder do parâmetro para :projectName se você estiver usando @Param
            "AND (:projectName IS NULL OR :projectName = 'all' OR r.project_name = :projectName)",
            nativeQuery = true)
    Optional<Double> findSumHorasTrabalhadasByProjectName(
            @Param("owner") String owner,
            @Param("projectName") String projectName
    );

    // Métodos Spring Data JPA (Mantidos)
    List<RegistosHoras> findByUserName(String estagiarioUsername);

    Page<RegistosHoras> findByUserNameAndProjectName(String name, String projectName, Pageable pageable);
    Page<RegistosHoras> findByUserName(String name, Pageable pageable);

    Page<RegistosHoras> findByProjectName(String projectName, Pageable pageable);

    Optional<RegistosHoras> findByPublicId(UUID attr0);
}
