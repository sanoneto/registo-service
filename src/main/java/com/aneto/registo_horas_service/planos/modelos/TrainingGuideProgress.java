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

import java.io.Serializable;

@Entity
@Table(name = "training_guide_progress", schema = "registos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TrainingGuideProgress {

    @EmbeddedId
    private TrainingGuideProgressId id;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class TrainingGuideProgressId implements Serializable {

        @Column(name = "username", nullable = false)
        private String username;

        @Column(name = "exercise_id", nullable = false)
        private String exerciseId;
    }
}