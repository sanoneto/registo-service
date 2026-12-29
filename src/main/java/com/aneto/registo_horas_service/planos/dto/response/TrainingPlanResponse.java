package com.aneto.registo_horas_service.planos.dto.response;


import com.aneto.registo_horas_service.planos.dto.ClinicalDay;
import com.aneto.registo_horas_service.planos.dto.DietPlan;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TrainingPlanResponse implements Serializable {

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
    private boolean legacyReadOnly;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean executionEligible;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean personalSessionEligible;

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private java.util.Map<String,SessionGuide> sessionGuides;

    private Boolean isExistingPlan;

    @JsonAlias("clinicalSummary")
    private String summary;

    @JsonProperty("dietPlan")
    private DietPlan dietPlan;

    @JsonProperty("userProfile")
    private UserProfileRequest userProfile;

    @JsonProperty("primaryDiagnosis")
    private String primaryDiagnosis;

    @JsonProperty("primaryObjective")
    private String primaryObjective;

    private ClinicalReview clinicalReview;

    public record ProgressionSnapshot(String strategy, String phaseAction, List<String> reasons,
            List<com.aneto.registo_horas_service.planos.service.ProgressionPolicy.Decision> decisions) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private ProgressionSnapshot progressionSnapshot;

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Week(int week, String instruction, Integer workSets, Integer dynamicReps, Integer seconds) {}
    public record HybridReview(String version, String cycle, String progression, String aerobic, List<String> alerts, List<Week> weeks) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private HybridReview hybridReview;
    private com.aneto.registo_horas_service.planos.dto.Prescription.Result deterministicPrescription;
    private Boolean reviewRequiredForEdits;

    // Written by PrescriptionGeneration, never accepted as an eligibility credential.
    public record ExternalReview(String specialist, String subject, java.time.Instant recordedAt,
                                 String policyVersion, String route) implements Serializable {}
    private ExternalReview externalReview;

    public record ClinicalReview(String reviewer, java.time.Instant reviewedAt, String policyVersion) {}

    @JsonProperty("validationStatus")
    private String validationStatus;

    @Builder.Default
    @JsonProperty("safetyDirectives")
    private List<String> safetyDirectives = new ArrayList<>();

    @Builder.Default
    @JsonProperty("clinicalPlan")
    private List<ClinicalDay> clinicalPlan = new ArrayList<>();

    @Builder.Default
    @JsonProperty("plan")
    private List<TrainingDay> plan = new ArrayList<>();
}