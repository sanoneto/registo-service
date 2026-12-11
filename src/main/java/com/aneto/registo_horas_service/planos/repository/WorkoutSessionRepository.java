package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.dto.Snapshot;
import com.aneto.registo_horas_service.planos.modelos.TrainingWorkoutSession;
import com.aneto.registo_horas_service.planos.modelos.TrainingWorkoutSession.TrainingWorkoutSessionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkoutSessionRepository extends JpaRepository<TrainingWorkoutSession, TrainingWorkoutSessionId> {

    @Query("""
            SELECT new com.aneto.registo_horas_service.planos.dto.Snapshot(
                s.revision,
                s.history
            )
            FROM TrainingWorkoutSession s
            WHERE s.id.username = :username
              AND s.id.planId = :planId
              AND s.id.planDay = :day
            """)
    Optional<Snapshot> findSnapshot(
            @Param("username") String username,
            @Param("planId") UUID planId,
            @Param("day") String day
    );

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO registos.training_workout_session (username, plan_id, plan_day, revision, history)
            VALUES (:username, :planId, :day, 1, CAST(:history AS jsonb))
            ON CONFLICT (username, plan_id, plan_day) DO NOTHING
            """, nativeQuery = true)
    int insertInitial(
            @Param("username") String username,
            @Param("planId") UUID planId,
            @Param("day") String day,
            @Param("history") String history
    );

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE registos.training_workout_session
            SET revision = revision + 1,
                history = CAST(:history AS jsonb)
            WHERE username = :username
              AND plan_id = :planId
              AND plan_day = :day
              AND revision = :revision
            """, nativeQuery = true)
    int updateWithRevision(
            @Param("history") String history,
            @Param("username") String username,
            @Param("planId") UUID planId,
            @Param("day") String day,
            @Param("revision") int revision
    );

    @Transactional
    default Optional<Snapshot> find(String username, UUID planId, String day) {
        return findSnapshot(username, planId, day);
    }

    @Transactional
    default boolean save(String username, UUID planId, String day, int revision, String history) {
        if (revision == 0) {
            return insertInitial(username, planId, day, history) == 1;
        }
        return updateWithRevision(history, username, planId, day, revision) == 1;
    }
}