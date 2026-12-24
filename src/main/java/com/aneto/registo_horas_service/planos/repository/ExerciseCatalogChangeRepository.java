package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ExerciseCatalogChangeRepository extends JpaRepository<ExerciseCatalogChange, Long> {
    @org.springframework.data.jpa.repository.Query(value = """
        SELECT DISTINCT ON (exercise_id, snapshot->>'sha256') *
        FROM registos.exercise_catalog_change
        WHERE action = 'STUDIO_EVENT' AND (CAST(:exercise AS bigint) IS NULL OR exercise_id = :exercise)
        ORDER BY exercise_id, snapshot->>'sha256', id DESC
        """, nativeQuery = true)
    java.util.List<ExerciseCatalogChange> studioEvents(@org.springframework.data.repository.query.Param("exercise") Long exercise);

    Page<ExerciseCatalogChange> findByExerciseIdOrderByIdDesc(Long exerciseId, Pageable page);
}
