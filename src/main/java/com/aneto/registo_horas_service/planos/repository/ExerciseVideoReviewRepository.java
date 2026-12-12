package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ExerciseVideoReviewRepository extends JpaRepository<ExerciseVideoReview, Long> {
    @Query("""
            select r from ExerciseVideoReview r
            where r.exerciseId in :ids
            and r.id = (select max(other.id) from ExerciseVideoReview other
                        where other.exerciseId = r.exerciseId and other.referenceHash = r.referenceHash)
            """)
    List<ExerciseVideoReview> latestFor(Collection<Long> ids);

    List<ExerciseVideoReview> findByExerciseIdOrderByIdDesc(Long exerciseId);
}
