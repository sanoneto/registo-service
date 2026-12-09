package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.PrecoPT;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PrecoPtRepository extends JpaRepository<PrecoPT, Long> {

    @Query("SELECT p FROM PrecoPT p WHERE LOWER(TRIM(p.nomePack)) = LOWER(TRIM(:nomePack))")
    Optional<PrecoPT> findByNomePackIgnoreCase(@Param("nomePack") String nomePack);
}