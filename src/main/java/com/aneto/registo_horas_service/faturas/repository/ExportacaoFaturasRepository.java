package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.ExportacaoFaturas;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;

public interface ExportacaoFaturasRepository extends Repository<ExportacaoFaturas, UUID> {
    ExportacaoFaturas save(ExportacaoFaturas lote);
    Optional<ExportacaoFaturas> findByEmpresaIdAndId(UUID empresa, UUID id);
    List<ExportacaoFaturas> findTop25ByEmpresaIdOrderByCriadaEmDescIdDesc(UUID empresa);
    long countByEmpresaIdAndEstadoIn(UUID empresa, Collection<ExportacaoFaturas.Estado> estados);

    @Query(value = """
            select * from registos.faturas_exportacao
            where estado = 'PENDENTE' or (estado = 'A_PROCESSAR' and reserva_ate <= :agora)
            order by criada_em, id limit 1 for update skip locked
            """, nativeQuery = true)
    Optional<ExportacaoFaturas> proxima(@Param("agora") Instant agora);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExportacaoFaturas e where e.empresaId = :empresa and e.id = :id")
    Optional<ExportacaoFaturas> bloquear(@Param("empresa") UUID empresa, @Param("id") UUID id);
}
