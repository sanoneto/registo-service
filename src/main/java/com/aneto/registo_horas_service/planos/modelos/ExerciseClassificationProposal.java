package com.aneto.registo_horas_service.planos.modelos;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "exercise_classification_proposal", schema = "registos")
@Getter
@NoArgsConstructor
public class ExerciseClassificationProposal {
    public enum Origin { MODEL_PROVIDER, ASSISTED_SAMPLE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "batch_id")
    private UUID batchId;
    @Column(name = "exercise_id")
    private Long exerciseId;
    @Column(name = "generated_at")
    private Instant generatedAt;
    private String actor;
    @Enumerated(EnumType.STRING)
    private Origin origin;
    private String version;
    @JdbcTypeCode(SqlTypes.JSON)
    private JsonNode baseline;
    @JdbcTypeCode(SqlTypes.JSON)
    private JsonNode proposal;
    @Column(name = "rejected_at")
    private Instant rejectedAt;
    @Column(name = "rejected_by")
    private String rejectedBy;
    private String rejection;

    public ExerciseClassificationProposal(UUID batchId, Long exerciseId, String actor, Origin origin, String version,
                                          JsonNode baseline, JsonNode proposal) {
        this.batchId = batchId;
        this.exerciseId = exerciseId;
        this.actor = actor;
        this.origin = origin;
        this.version = version;
        this.baseline = baseline;
        this.proposal = proposal;
        this.generatedAt = Instant.now();
    }

    public void reject(String actor, String reason) {
        if (rejectedAt != null) throw new IllegalStateException("A proposta já foi rejeitada.");
        rejectedAt = Instant.now();
        rejectedBy = actor;
        rejection = reason;
    }
}
