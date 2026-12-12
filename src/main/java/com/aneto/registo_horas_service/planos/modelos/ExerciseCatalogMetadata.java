package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "exercise_catalog_metadata", schema = "registos")
@Getter
@Setter
@NoArgsConstructor
public class ExerciseCatalogMetadata {
    public enum State { PENDING_REVIEW, PROPOSED, VERIFIED, REJECTED }
    public enum RelationKind { REGRESSION, PROGRESSION, EQUIVALENT }

    @Id
    @Column(name = "exercise_id")
    private Long exerciseId;
    @Version
    private long revision;
    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();
    @Enumerated(EnumType.STRING)
    private State state = State.PENDING_REVIEW;
    @JdbcTypeCode(SqlTypes.JSON)
    private ExerciseMetadata metadata;

    @ElementCollection
    @CollectionTable(name = "exercise_catalog_relation", schema = "registos",
            joinColumns = @JoinColumn(name = "exercise_id"))
    private Set<Relation> relations = new LinkedHashSet<>();

    public ExerciseCatalogMetadata(Long exerciseId) {
        this.exerciseId = exerciseId;
    }

    @Embeddable
    public record Relation(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.PositiveOrZero @Column(name = "target_exercise_id") Long targetExerciseId,
                           @jakarta.validation.constraints.NotNull @Enumerated(EnumType.STRING) RelationKind kind) {}
}
