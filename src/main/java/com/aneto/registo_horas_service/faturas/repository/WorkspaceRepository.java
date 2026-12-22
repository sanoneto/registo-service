package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.BusinessEntry;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import java.util.List;
import java.util.UUID;

public interface WorkspaceRepository extends Repository<BusinessEntry, UUID> {
    @Query(value = "SELECT EXISTS(SELECT FROM registos.business_access WHERE empresa_id = ?1 AND (NOT ?2 OR suite))", nativeQuery = true)
    boolean entitled(UUID company, boolean suite);
    List<BusinessEntry> findByEmpresaIdOrderByEntryDateDescIdAsc(UUID company);
    boolean existsByEmpresaIdAndIdAndKind(UUID company, UUID id, BusinessEntry.Kind kind);
    BusinessEntry saveAndFlush(BusinessEntry value);
}
