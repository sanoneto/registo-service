package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "exercise_classification_budget", schema = "registos")
public class ExerciseClassificationBudget {
    @Id
    private Integer id;
}
