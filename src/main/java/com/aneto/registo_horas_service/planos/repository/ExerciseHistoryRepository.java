package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.dto.ExerciseHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExerciseHistoryRepository extends JpaRepository<ExerciseHistoryEntity, Long> {
    @org.springframework.data.jpa.repository.Query(value = """
        SELECT h.* FROM registos.exercise_history h
        JOIN registos.planos p ON CAST(p.id AS text) = h.plan_id
        WHERE h.username = :username AND h.exercise_name = :exerciseName
          AND CAST(p.cliente_id AS text) = :username AND p.conta_associada
          AND p.aprovado_em IS NOT NULL AND CAST(p.aprovado_por AS text) = p.especialista
          AND p.estado_plano = 'ATIVO' AND p.estado_pedido = 'FINALIZADO'
          AND p.data_inicio <= CURRENT_DATE AND (p.data_fim IS NULL OR p.data_fim >= CURRENT_DATE)
          AND NOT EXISTS (SELECT 1 FROM billing.training_access a WHERE a.plan_id=p.id
             AND (a.access_state IS DISTINCT FROM 'ACTIVE' OR a.valid_until <= CURRENT_TIMESTAMP))
        ORDER BY h.registered_at DESC
        """,nativeQuery=true)
    List<ExerciseHistoryEntity> findByUsernameAndExerciseNameOrderByRegisteredAtDesc(String username, String exerciseName);

}