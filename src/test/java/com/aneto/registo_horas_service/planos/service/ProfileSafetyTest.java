package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException;
import org.junit.jupiter.api.Test;

import static com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.*;
import static org.junit.jupiter.api.Assertions.*;

class ProfileSafetyTest {
    private final ProfileValidationService validation = new ProfileValidationService();
    private final ClinicalEligibilityService eligibility = new ClinicalEligibilityService();

    @Test
    void validatesGenerationProfileWithoutChangingLegacyValues() {
        var profile = adult();
        assertDoesNotThrow(() -> validation.validate(profile));
        profile.setDurationPerSession("1h 30 min");
        assertDoesNotThrow(() -> validation.validate(profile));
        profile.setDurationPerSession("30-45");
        assertThrows(IllegalArgumentException.class, () -> validation.validate(profile));
        profile.setDurationPerSession("30 min");
        profile.setFrequencyPerWeek(7);
        assertDoesNotThrow(() -> validation.validate(profile));
        profile.setFrequencyPerWeek(8);
        assertThrows(IllegalArgumentException.class, () -> validation.validate(profile));
        profile.setFrequencyPerWeek(2);
        profile.setWeightKg(Double.POSITIVE_INFINITY);
        assertThrows(IllegalArgumentException.class, () -> validation.validate(profile));
    }

    @Test
    void resolvesRealProtocolIdsAndRejectsUnsupportedPrograms() {
        assertEquals(TrainingProtocol.FST7_GLUTEOS_HIPERTROFIA, TrainingProtocol.fromId("f_st7"));
        assertEquals(TrainingProtocol.NASM_FORCA_MAXIMA, TrainingProtocol.fromId("nasm_forca_maxima"));
        assertThrows(IllegalArgumentException.class, () -> TrainingProtocol.fromId("phat"));
        assertThrows(IllegalArgumentException.class, () -> TrainingProtocol.fromId("invalid"));
    }

    @Test
    void requiresReviewForADeclaredLimitationEvenWithoutAReport() {
        var profile = adult();
        profile.setPathology("Lesão no joelho");
        assertThrows(ClinicalReviewRequiredException.class, () -> eligibility.requireAutomaticEligibility(profile));
    }

    @Test
    void absenceOfSymptomsInFreeTextDoesNotClearAReportOrCreateADiagnosis() {
        var profile = adult();
        profile.setMedicalReportText("Sem sinais de lesão lombar.");
        assertThrows(ClinicalReviewRequiredException.class, () -> eligibility.requireAutomaticEligibility(profile));
    }

    @Test
    void accountsForAgeFunctionalCapacityAndCurrentActivity() {
        var profile = adult();
        assertDoesNotThrow(() -> eligibility.requireAutomaticEligibility(profile));
        profile.setAge(17);
        assertTrue(eligibility.requiresReview(profile));
        profile.setAge(74);
        profile.setClinicalScreening(new ClinicalScreening(false, false, false, NEEDS_ADAPTATION));
        assertTrue(eligibility.requiresReview(profile));
        profile.setClinicalScreening(new ClinicalScreening(false, false, false, INDEPENDENT));
        assertFalse(eligibility.requiresReview(profile));
        profile.setProtocol("nasm_potencia");
        assertTrue(eligibility.requiresReview(profile));
        profile.setProtocol("nasm_estabilizacao");
        profile.setClinicalScreening(new ClinicalScreening(true, true, false, INDEPENDENT));
        assertTrue(eligibility.requiresReview(profile));
    }

    @Test
    void phaseTwoIntakeKeepsLegacyAndClinicalGuards() {
        var p = adult();
        p.setProtocol("nasm_resistencia_forca");
        assertThrows(IllegalArgumentException.class, () -> validation.validate(p));
        validation.validate(p, true);
        assertThrows(ClinicalReviewRequiredException.class, () -> eligibility.requireAutomaticEligibility(p, true));
        p.setExerciseHistory("intermediate_1_2y");
        p.setClinicalScreening(new ClinicalScreening(true, false, false, INDEPENDENT));
        eligibility.requireAutomaticEligibility(p, true);
        assertTrue(eligibility.requiresReview(p));
        p.setClinicalScreening(new ClinicalScreening(true, true, false, INDEPENDENT));
        assertThrows(ClinicalReviewRequiredException.class, () -> eligibility.requireAutomaticEligibility(p, true));
    }

    private UserProfileRequest adult() {
        return UserProfileRequest.builder().age(30).weightKg(70.0).heightCm(170.0).objective("Saúde")
                .exerciseHistory("sedentary").frequencyPerWeek(2).durationPerSession("30 min")
                .clinicalScreening(new ClinicalScreening(false, false, false, INDEPENDENT)).build();
    }
}
