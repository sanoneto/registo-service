package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.ImportacaoFatura;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ImportacaoFaturaRepository extends Repository<ImportacaoFatura, UUID> {
    ImportacaoFatura save(ImportacaoFatura importacao);
    Optional<ImportacaoFatura> findByEmpresaIdAndId(UUID empresaId, UUID id);
    List<ImportacaoFatura> findTop25ByEmpresaIdAndEstadoNotOrderByCriadaEmDescIdDesc(
            UUID empresaId, ImportacaoFatura.Estado estado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ImportacaoFatura i where i.empresaId = :empresaId and i.id = :id")
    Optional<ImportacaoFatura> bloquear(@Param("empresaId") UUID empresaId, @Param("id") UUID id);
}
