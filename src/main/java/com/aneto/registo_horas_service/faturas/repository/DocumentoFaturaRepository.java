package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.DocumentoFatura;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentoFaturaRepository extends Repository<DocumentoFatura, UUID> {
    DocumentoFatura save(DocumentoFatura documento);
    void flush();
    List<DocumentoFatura> findByEmpresaIdAndImportacaoIdInAndDefinitivoTrueOrderByImportacaoIdAscOrdemAsc(UUID empresa, java.util.Collection<UUID> importacoes);
    List<DocumentoFatura> findByEmpresaIdAndImportacaoIdAndRetiradoEmIsNullOrderByOrdem(UUID empresaId, UUID importacaoId);
    Optional<DocumentoFatura> findByEmpresaIdAndImportacaoIdAndIdAndRetiradoEmIsNull(UUID empresaId, UUID importacaoId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DocumentoFatura d where d.empresaId = :empresa and d.importacaoId = :importacao and d.id = :id")
    Optional<DocumentoFatura> bloquear(@Param("empresa") UUID empresa, @Param("importacao") UUID importacao, @Param("id") UUID id);

    @Query(value = """
            select * from registos.faturas_documento
            where retirado_em is not null and definitivo = false and limpar_apos <= now()
            order by limpar_apos, id limit 1 for update skip locked
            """, nativeQuery = true)
    Optional<DocumentoFatura> proximoParaLimpar();
}
