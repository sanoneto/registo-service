package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExerciseCatalogMetadataRepository extends JpaRepository<ExerciseCatalogMetadata, Long> {
    List<ExerciseCatalogMetadata> findAllByStateOrderByExerciseId(ExerciseCatalogMetadata.State state);
}
