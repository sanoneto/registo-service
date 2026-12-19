package com.aneto.registo_horas_service.planos.modelos;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@org.hibernate.annotations.Immutable
@Table(name = "exercise_catalog_change", schema = "registos")
@Getter
@NoArgsConstructor
public class ExerciseCatalogChange {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "exercise_id")
    private Long exerciseId;
    @Column(name = "changed_at")
    private Instant changedAt;
    private String actor;
    private String action;
    @Column(length = 500)
    private String detail;
    @JdbcTypeCode(SqlTypes.JSON)
    private JsonNode snapshot;

    public ExerciseCatalogChange(Long exerciseId, String actor, String action, String detail, JsonNode snapshot) {
        this.exerciseId = exerciseId;
        this.actor = actor;
        this.action = action;
        this.detail = detail;
        this.snapshot = snapshot;
        this.changedAt = Instant.now();
    }
}
