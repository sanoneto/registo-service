package com.aneto.registo_horas_service.planos.dto;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class TrainingHistory {
    private TrainingHistory() {}

    public enum Source { PRACTITIONER_DECLARED, PROFESSIONAL_OBSERVED, SYSTEM_CALCULATED }
    public enum Technique { CONTROLLED, DEGRADED }
    public enum Symptom { NONE, USUAL_MUSCLE_SORENESS, REQUIRES_REVIEW }
    public enum Completion { COMPLETE, INCOMPLETE, UNKNOWN }

    public record SetInput(@NotNull @PositiveOrZero Long exerciseId, @NotNull @PositiveOrZero Long exerciseRevision,
                           @Min(1) @Max(30) int set, @DecimalMin("0") @DecimalMax("1500") BigDecimal actualKg,
                           @Min(0) @Max(200) Integer actualReps, @Min(1) @Max(3600) Integer elapsedSeconds,
                           @Min(1) @Max(10) Integer rpe, @Min(0) @Max(10) Integer rir,
                           Technique technique, Symptom symptom, Boolean tolerated, @NotNull Boolean completed, Instant performedAt) {}

    public record CheckIn(@Min(1) @Max(5) Integer fatigue, @Min(1) @Max(5) Integer sleepQuality,
                          @Min(0) @Max(5) Integer soreness, Boolean functionalLimitation) {}

    public record Submission(@NotBlank @Pattern(regexp = "[0-9a-f]{64}") String planVersion,
                             @NotBlank @Size(max = 120) String day, @NotNull Instant performedAt,
                             @NotEmpty @Size(max = 180) List<@NotNull @Valid SetInput> sets,
                             @Valid CheckIn checkIn) {}

    public record SetRecord(SetInput observation, Integer prescribedRepsMin, Integer prescribedRepsMax,
                            BigDecimal prescribedKg, Integer prescribedSetsMin, Set<Muscle> primaryMuscles) {}

    public record Details(String protocolId, Source observationSource, Source calculationSource,
                          Completion completion, Source checkInSource, CheckIn checkIn, List<SetRecord> sets) {}

    public record Session(UUID sessionKey, UUID planId, String planVersion, String day, Instant performedAt,
                          LocalDate trainingWeek, Instant recordedAt, String recordedBy, Details details) {}
}
