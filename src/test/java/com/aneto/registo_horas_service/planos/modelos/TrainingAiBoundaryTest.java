package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException;
import com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.Map;

import static com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingAiBoundaryTest {
    private final ChatModel model = mock(ChatModel.class);
    private final ExerciseVideoService catalog = mock(ExerciseVideoService.class);
    private final Training training = new Training(model, new ObjectMapper(), catalog,
            new TrainingValidator(catalog), new TrainingPromptBuilder(), new ClinicalEligibilityService());

    @Test
    void sendsNoPromptWhenClinicalReviewIsRequired() {
        var profile = profile();
        profile.setPathology("Limitação lombar");
        assertThrows(ClinicalReviewRequiredException.class,
                () -> training.generateTrainingPlan(profile, List.of(), 1));
        verifyNoInteractions(model);
    }

    @Test
    void approvalAndDiagnosisInModelOutputNeverBecomeClinicalMetadata() {
        when(catalog.getExerciseDictionary()).thenReturn(Map.of("PERNAS", List.of("Agachamento assistido")));
        ChatResponse reply = mock(ChatResponse.class, RETURNS_DEEP_STUBS);
        when(reply.getResult().getOutput().getContent()).thenReturn("""
                {"primaryDiagnosis":"Diagnóstico inventado","validationStatus":"APROVADO",
                 "safetyDirectives":["aprovado pelo modelo"],
                 "plan":[{"day":"A","exercises":[{"name":"Agachamento assistido","sets":"2","reps":"12","rpe":"5-6"}]}]}
                """);
        when(model.call(any(Prompt.class))).thenReturn(reply);
        var plan = training.generateTrainingPlan(profile(), List.of(), 1);
        assertEquals("VALIDACAO_TECNICA", plan.getValidationStatus());
        assertNull(plan.getPrimaryDiagnosis());
        assertNull(plan.getClinicalReview());
        assertTrue(plan.getSafetyDirectives().isEmpty());
    }

    private UserProfileRequest profile() {
        return UserProfileRequest.builder().age(30).weightKg(70.0).heightCm(170.0).objective("Saúde")
                .exerciseHistory("sedentary").frequencyPerWeek(1).durationPerSession("30 min")
                .clinicalScreening(new ClinicalScreening(false, false, false, INDEPENDENT)).build();
    }
}
