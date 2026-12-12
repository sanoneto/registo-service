package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseClassificationBudget;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface ExerciseClassificationBudgetRepository extends JpaRepository<ExerciseClassificationBudget, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from ExerciseClassificationBudget b where b.id = 1")
    Optional<ExerciseClassificationBudget> lockPilot();
}
