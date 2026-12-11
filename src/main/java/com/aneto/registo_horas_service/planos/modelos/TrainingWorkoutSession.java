package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.util.UUID;

@Entity
@Table(name = "training_workout_session", schema = "registos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TrainingWorkoutSession {

    @EmbeddedId
    private TrainingWorkoutSessionId id;

    @Column(name = "revision", nullable = false)
    private Integer revision;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "history", columnDefinition = "jsonb", nullable = false)
    private String history;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class TrainingWorkoutSessionId implements Serializable {

        @Column(name = "username", nullable = false)
        private String username;

        @Column(name = "plan_id", nullable = false)
        private UUID planId;

        @Column(name = "plan_day", length = 120, nullable = false)
        private String planDay;
    }
}