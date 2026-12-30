package com.aneto.registo_horas_service.planos.dto.request;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.enums.BodyType;
import com.aneto.registo_horas_service.planos.enums.Gender;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileRequest {

    public enum RecipientMode { EXISTING, NEW_CLIENT, DRAFT }
    private RecipientMode recipientMode;
    public boolean privateRecipient() {
        return recipientMode == RecipientMode.NEW_CLIENT || recipientMode == RecipientMode.DRAFT;
    }
    private String studentUsername;
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private java.util.UUID requestedSpecialistId;

    @NotNull(message = "Tipo de corpo é obrigatório")
    private BodyType bodyType;

    @NotNull(message = "Género é obrigatório")
    private Gender gender;

    @Min(0) @Max(120)
    private Integer age;

    private Double heightCm;
    private Double weightKg;
    private String exerciseHistory;
    private String pathology;
    private ClinicalScreening clinicalScreening;
    private PrescriptionIntake prescriptionIntake;
    private TrainingRoutine routine;
    private java.util.Set<Long> preferredExerciseIds;
    public enum CommercialGoal { FAT_LOSS }
    private CommercialGoal commercialGoal;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String fitnessRoute;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean maintenance;

    @NotNull(message = "A frequência deve ser informada")
    @Min(1) @Max(7)
    private Integer frequencyPerWeek;
    @lombok.ToString.Exclude
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private WeeklyPreferences weeklyPreferences;

    private String objective;
    private String trainingLocation;
    private String equipmentAvailable;
    private String durationPerSession;
    // Absent on archived plans, where minutes referred to the complete session.
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean mainBlockDuration;

    private String country;
    private String city;
    private String location;
    private String recommended;

    private String studentName;
    private String protocol;
    private boolean automaticPhase;
    private Double bodyFat;
    @lombok.ToString.Exclude
    private BodyAssessment bodyAssessment;
    private Integer mealsPerDay;
    @lombok.ToString.Exclude
    private FoodPreferences foodPreferences;

    private String medicalReportText;

    @JsonProperty("ReportVisbobyText")
    @JsonAlias({"reportVisbobyText", "reportVisbodyText", "visualBodyReportText", "ReportVisbodyText"})
    private String reportVisbobyText;

    // Métricas do VisBody para lógica condicional em Java
    private Double visbodyBodyFatPct;
    private Double visbodySkeletalMuscleKg;
    private Double visbodyBmrKcal;

    private String alunoTempId;
}