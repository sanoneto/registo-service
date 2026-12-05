package com.aneto.registo_horas_service.registoHoras.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrcamentoMensalRepository extends JpaRepository<OrcamentoMensalEntity, Long> {

    Optional<OrcamentoMensalEntity> findByUserPublicIdAndMesReferencia(
            UUID userPublicId,
            String mesReferencia
    );

    List<OrcamentoMensalEntity> findAllByUserPublicIdOrderByMesReferenciaDesc(
            UUID userPublicId
    );
}