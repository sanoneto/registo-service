package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.TrainingGuideProgress;
import com.aneto.registo_horas_service.planos.modelos.TrainingGuideProgress.TrainingGuideProgressId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface GuideProgressRepository extends JpaRepository<TrainingGuideProgress, TrainingGuideProgressId> {

    @Query("""
            SELECT p.id.exerciseId
            FROM TrainingGuideProgress p
            WHERE p.id.username = :username
            """)
    List<String> findCompletedExercises(@Param("username") String username);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO registos.training_guide_progress (username, exercise_id)
            VALUES (:username, :exerciseId)
            ON CONFLICT (username, exercise_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("username") String username, @Param("exerciseId") String exerciseId);

    @Transactional
    default void setCompleted(String username, String exerciseId, boolean completed) {
        if (completed) {
            insertIfAbsent(username, exerciseId);
            return;
        }
        deleteById(new TrainingGuideProgressId(username, exerciseId));
    }
}