package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.Empresa;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmpresaRepository extends Repository<Empresa, UUID> {
    Optional<Empresa> findById(UUID id);

    <S extends Empresa> S saveAndFlush(S empresa);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Empresa e where e.id = :empresaId")
    Optional<Empresa> bloquearPorId(@Param("empresaId") UUID empresaId);
}
