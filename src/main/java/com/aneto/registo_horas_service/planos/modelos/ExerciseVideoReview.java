package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "exercise_video_review", schema = "registos")
@Getter
@NoArgsConstructor
public class ExerciseVideoReview {
    public enum State {
        PENDING, AVAILABLE_UNCONFIRMED, CONTENT_VERIFIED, UNAVAILABLE, POTENTIALLY_INCOMPATIBLE;

        public boolean blocksPlayback() {
            return this == UNAVAILABLE || this == POTENTIALLY_INCOMPATIBLE;
        }
    }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "exercise_id")
    private Long exerciseId;
    @Column(name = "reference_hash")
    private String referenceHash;
    @Enumerated(EnumType.STRING)
    private State state;
    private String evidence;
    private String reviewer;
    @Column(name = "observed_at")
    private Instant observedAt;

    public ExerciseVideoReview(long exerciseId, String referenceHash, State state, String evidence, String reviewer) {
        this.exerciseId = exerciseId;
        this.referenceHash = referenceHash;
        this.state = state;
        this.evidence = evidence;
        this.reviewer = reviewer;
        this.observedAt = Instant.now();
    }
}
