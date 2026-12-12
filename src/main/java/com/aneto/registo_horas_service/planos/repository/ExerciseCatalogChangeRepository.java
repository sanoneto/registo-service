package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ExerciseCatalogChangeRepository extends JpaRepository<ExerciseCatalogChange, Long> {
    Page<ExerciseCatalogChange> findByExerciseIdOrderByIdDesc(Long exerciseId, Pageable page);
}
