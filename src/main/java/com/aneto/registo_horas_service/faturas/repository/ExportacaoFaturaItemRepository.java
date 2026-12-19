package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.ExportacaoFaturaItem;
import org.springframework.data.repository.Repository;
import java.util.List;
import java.util.UUID;

public interface ExportacaoFaturaItemRepository extends Repository<ExportacaoFaturaItem, UUID> {
    List<ExportacaoFaturaItem> saveAll(Iterable<ExportacaoFaturaItem> itens);
    List<ExportacaoFaturaItem> findByEmpresaIdAndExportacaoIdOrderByOrdem(UUID empresa, UUID exportacao);
}
