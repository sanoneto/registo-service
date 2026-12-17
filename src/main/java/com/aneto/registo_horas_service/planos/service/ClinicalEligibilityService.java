package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException;
import com.aneto.registo_horas_service.planos.modelos.TrainingUtils;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class ClinicalEligibilityService {
    public static final String POLICY_VERSION = "2";
    private static final Set<String> NO_LIMITATION = Set.of(
            "", "nenhuma", "nenhuma limitacao relatada", "none");
    private static final Set<String> EXPERIENCED = Set.of(
            "intermediate_6_12m", "intermediate_1_2y", "advanced_2_5y", "elite_5y", "athlete");
    private static final Set<TrainingProtocol> HIGH_DEMAND = Set.of(
            TrainingProtocol.NASM_FORCA_MAXIMA, TrainingProtocol.NASM_POTENCIA,
            TrainingProtocol.HEAVY_DUTY, TrainingProtocol.GERMAN_VOLUME,
            TrainingProtocol.FST7_GLUTEOS_HIPERTROFIA, TrainingProtocol.WEIGHT_LOSS_METABOLIC);

    public void requireAutomaticEligibility(UserProfileRequest profile) {
        requireAutomaticEligibility(profile, false);
    }

    public void requireAutomaticEligibility(UserProfileRequest profile, boolean deterministic) {
        ClinicalScreening screening = profile.getClinicalScreening();
        if (screening != null && Boolean.TRUE.equals(screening.concerningSymptoms())) {
            throw new ClinicalReviewRequiredException("Prescrição suspensa. Os sintomas declarados requerem avaliação profissional.");
        }
        if (requiresReview(profile, deterministic)) {
            throw new ClinicalReviewRequiredException("O perfil requer revisão profissional antes da prescrição. Nenhum plano automático foi gerado.");
        }
    }

    public boolean requiresReviewForExecution(TrainingPlanResponse plan) {
        return plan.getClinicalReview() != null || Boolean.TRUE.equals(plan.getReviewRequiredForEdits())
                || (plan.getClinicalPlan() != null && !plan.getClinicalPlan().isEmpty())
                || (plan.getPrimaryDiagnosis() != null && !plan.getPrimaryDiagnosis().isBlank())
                || "REVISTO_POR_PROFISSIONAL".equals(plan.getValidationStatus())
                || "LEGADO_SEM_REVISAO_REGISTADA".equals(plan.getValidationStatus())
                || requiresReview(plan.getUserProfile());
    }

    public boolean requiresReview(UserProfileRequest profile) {
        return requiresReview(profile, false);
    }

    private boolean requiresReview(UserProfileRequest profile, boolean deterministic) {
        if (profile == null) return true;
        ClinicalScreening screening = profile.getClinicalScreening();
        if (profile.getAge() == null || profile.getAge() < 18 || screening == null
                || screening.activeRegularly() == null
                || !Boolean.FALSE.equals(screening.concerningSymptoms())
                || !Boolean.FALSE.equals(screening.knownCondition())
                || screening.functionalCapacity() != ClinicalScreening.FunctionalCapacity.INDEPENDENT
                || !NO_LIMITATION.contains(TrainingUtils.stripAccentsAndNormalize(profile.getPathology()))
                || hasText(profile.getMedicalReportText()) || hasText(profile.getReportVisbobyText())) {
            return true;
        }
        if (deterministic && "nasm_resistencia_forca".equals(profile.getProtocol())) {
            return !Boolean.TRUE.equals(screening.activeRegularly()) || profile.getExerciseHistory() == null
                    || !EXPERIENCED.contains(profile.getExerciseHistory());
        }
        TrainingProtocol protocol;
        try {
            protocol = TrainingProtocol.fromId(profile.getProtocol());
        } catch (IllegalArgumentException unsupportedLegacyProtocol) {
            return true;
        }
        return protocol == TrainingProtocol.REABILITACAO_POSTURAL
                || (HIGH_DEMAND.contains(protocol) && (!Boolean.TRUE.equals(screening.activeRegularly())
                || profile.getExerciseHistory() == null || !EXPERIENCED.contains(profile.getExerciseHistory())));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
