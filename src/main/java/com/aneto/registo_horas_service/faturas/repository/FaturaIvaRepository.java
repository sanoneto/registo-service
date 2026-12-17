package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.FaturaIva;
import org.springframework.data.repository.Repository;
import java.util.UUID;

public interface FaturaIvaRepository extends Repository<FaturaIva, UUID> {
    FaturaIva save(FaturaIva parcela);
    java.util.List<FaturaIva> findByEmpresaIdAndFaturaIdOrderByRegiaoAscRegimeAscTaxaAscIdAsc(UUID empresaId, UUID faturaId);
    java.util.List<FaturaIva> findByEmpresaIdAndFaturaIdInOrderByFaturaIdAscRegiaoAscRegimeAscTaxaAscIdAsc(UUID empresaId, java.util.Collection<UUID> faturas);
}
