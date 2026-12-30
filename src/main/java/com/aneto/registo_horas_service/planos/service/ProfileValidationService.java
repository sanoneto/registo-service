package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import com.aneto.registo_horas_service.planos.modelos.TrainingUtils;
import com.aneto.registo_horas_service.planos.modelos.WeeklyRules;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ProfileValidationService {
    private static final Set<String> EXPERIENCE_LEVELS = Set.of("sedentary", "beginner_0_6m",
            "return_long", "return_short", "intermediate_6_12m", "intermediate_1_2y",
            "advanced_2_5y", "elite_5y", "athlete");
    private static final Pattern DURATION = Pattern.compile(
            "(?iu)^\\s*(?:[0-9]{1,3}(?:\\s*(?:min(?:uto(?:s)?)?\\.?))?|[0-9]{1,2}\\s*h(?:\\s*[0-9]{1,2}(?:\\s*(?:min(?:uto(?:s)?)?\\.?))?)?)\\s*$");

    public void validate(UserProfileRequest profile) {
        validate(profile, false);
    }

    public void validate(UserProfileRequest profile, boolean deterministic) {
        validateRequest(profile, deterministic);
        if (!(deterministic && "nasm_resistencia_forca".equals(profile.getProtocol()))) {
            profile.setProtocol(TrainingProtocol.fromId(profile.getProtocol()).getId());
        }
    }

    public void validateRequest(UserProfileRequest profile, boolean deterministic) {
        if (profile == null) throw new IllegalArgumentException("Informe o perfil do praticante.");
        WeeklyRules.validate(profile);
        if (profile.getBodyAssessment() != null) {
            if (!deterministic) throw new IllegalArgumentException("Avaliacao corporal apenas no motor local.");
            profile.getBodyAssessment().validate();
        }
        if (profile.getAge() == null || profile.getAge() < 1 || profile.getAge() > 120) {
            throw new IllegalArgumentException("Informe uma idade válida em anos.");
        }
        if (!isPositiveFinite(profile.getHeightCm()) || !isPositiveFinite(profile.getWeightKg())) {
            throw new IllegalArgumentException("Informe altura em centímetros e peso em quilogramas, com valores positivos.");
        }
        if (profile.getObjective() == null || profile.getObjective().isBlank()
                || profile.getExerciseHistory() == null || !EXPERIENCE_LEVELS.contains(profile.getExerciseHistory())) {
            throw new IllegalArgumentException("Informe o objetivo e a experiência de treino.");
        }
        if (profile.getFrequencyPerWeek() == null || profile.getFrequencyPerWeek() < 1
                || profile.getFrequencyPerWeek() > 7) {
            throw new IllegalArgumentException("A geração suporta entre 1 e 7 sessões por semana.");
        }
        String duration = profile.getDurationPerSession();
        if (duration != null && (!DURATION.matcher(duration).matches()
                || TrainingUtils.extrairMinutosTotais(duration) <= 0)) {
            throw new IllegalArgumentException("Informe uma duração positiva em minutos ou horas.");
        }
        if (profile.getBodyFat() != null && (!isPositiveFinite(profile.getBodyFat()) || profile.getBodyFat() >= 100)) {
            throw new IllegalArgumentException("A percentagem de gordura corporal deve estar entre 0 e 100.");
        }
        if (profile.getMealsPerDay() != null && profile.getMealsPerDay() < 1) {
            throw new IllegalArgumentException("O número de refeições deve ser positivo.");
        }

    }

    public void validateClientRequest(UserProfileRequest profile) {
        validateRequest(profile, true);
        var screening = profile.getClinicalScreening();
        if (screening == null || screening.activeRegularly() == null || screening.concerningSymptoms() == null
                || screening.knownCondition() == null || screening.functionalCapacity() == null) {
            throw new IllegalArgumentException("Complete a triagem clínica.");
        }
        var intake = profile.getPrescriptionIntake();
        if (profile.privateRecipient() || (intake != null && (intake.initialAssessment() != null
                || (intake.observedPowerRevisions() != null && !intake.observedPowerRevisions().isEmpty())
                || (intake.professionallyObservedPreparation() != null && !intake.professionallyObservedPreparation().isEmpty())))) {
            throw new org.springframework.security.access.AccessDeniedException("A avaliação é reservada ao especialista.");
        }
    }

    private boolean isPositiveFinite(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }
}
