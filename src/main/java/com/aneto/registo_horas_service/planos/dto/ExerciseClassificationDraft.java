package com.aneto.registo_horas_service.planos.dto;

import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.Set;

public record ExerciseClassificationDraft(
        @NotNull @PositiveOrZero Long exerciseId,
        @NotBlank @Size(max = 900) String biomechanics,
        @NotBlank @Size(max = 900) String rationale,
        @NotEmpty @Size(max = 30) Set<@NotBlank String> uncertainFields,
        @NotEmpty @Size(max = 6) Set<@NotBlank String> sourceIds,
        @NotNull ExerciseMetadata metadata,
        @NotNull @Size(max = 30) Set<@NotNull @Valid SuggestedRelation> relations) {

    public record SuggestedRelation(@NotNull @PositiveOrZero Long targetExerciseId,
                                    @NotNull RelationKind kind,
                                    @NotBlank @Size(max = 500) String rationale) {}
}
