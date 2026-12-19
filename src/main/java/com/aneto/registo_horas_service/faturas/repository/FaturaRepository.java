package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.Fatura;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FaturaRepository extends Repository<Fatura, UUID>, JpaSpecificationExecutor<Fatura> {
    Fatura saveAndFlush(Fatura fatura);
    Optional<Fatura> findByEmpresaIdAndImportacaoId(UUID empresaId, UUID importacaoId);
    Optional<Fatura> findByEmpresaIdAndId(UUID empresaId, UUID id);

    @Query("""
            select f.nomeEmitente from Fatura f
            where f.empresaId = :empresa and f.paisEmitente = :pais and f.nifEmitente = :nif
              and f.nomeEmitente is not null and trim(f.nomeEmitente) <> ''
            order by f.confirmadaEm desc, f.id desc
            """)
    List<String> nomesRecentesDoEmitente(@Param("empresa") UUID empresa, @Param("pais") String pais,
                                         @Param("nif") String nif, Pageable pagina);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Fatura f where f.empresaId = :empresa and f.id = :id")
    Optional<Fatura> bloquearPorEmpresaEId(@Param("empresa") UUID empresa, @Param("id") UUID id);
}
