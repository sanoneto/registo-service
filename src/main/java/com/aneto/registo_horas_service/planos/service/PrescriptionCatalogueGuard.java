package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.Result;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class PrescriptionCatalogueGuard {
    private final ExerciseCatalogMetadataRepository catalogue;
    private final CatalogueRevisionCompatibility compatibility;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    TechnicalCatalogue technical;
    void requireCurrent(Result prescription) {
        if (prescription == null) return;
        var doses = prescription.plan().sessions().stream().flatMap(session -> session.blocks().stream())
                .flatMap(block -> block.items().stream()).map(item -> item.dose()).toList();
        var revisions = catalogue.findAllById(doses.stream().map(dose -> dose.exerciseId()).distinct().toList())
                .stream().collect(Collectors.toMap(ExerciseCatalogMetadata::getExerciseId, row -> row));
        if (doses.isEmpty() || doses.stream().anyMatch(dose ->
                (dose.exerciseId() == 49 && dose.role() == ProtocolRegistry.Role.POWER)
                        || !(TechnicalCatalogue.inferred(dose.catalogRevision())
                            ? technical!=null && technical.current(revisions.get(dose.exerciseId()),dose.catalogRevision())!=null
                            : compatibility.accepts(revisions.get(dose.exerciseId()), dose.catalogRevision())))) {
            throw new AccessDeniedException("A revisão do catálogo mudou. A prescrição requer nova validação.");
        }
    }
}
