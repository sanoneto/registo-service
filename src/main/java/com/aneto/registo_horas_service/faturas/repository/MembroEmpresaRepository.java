package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.MembroEmpresa;
import com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembroEmpresaRepository extends Repository<MembroEmpresa, UUID> {
    @EntityGraph(attributePaths = "empresa")
    List<MembroEmpresa> findByUserPublicIdAndAtivoTrueOrderByEmpresaDenominacaoAscEmpresaIdAsc(UUID userPublicId);

    Optional<MembroEmpresa> findByEmpresaIdAndUserPublicId(UUID empresaId, UUID userPublicId);

    List<MembroEmpresa> findByEmpresaIdOrderByUserPublicIdAsc(UUID empresaId);

    boolean existsByEmpresaIdAndUserPublicIdAndPapelAndAtivoTrue(UUID empresaId, UUID userPublicId, PapelEmpresa papel);

    long countByEmpresaIdAndPapelAndAtivoTrue(UUID empresaId, PapelEmpresa papel);

    MembroEmpresa save(MembroEmpresa membro);

    <S extends MembroEmpresa> S saveAndFlush(S membro);
}
