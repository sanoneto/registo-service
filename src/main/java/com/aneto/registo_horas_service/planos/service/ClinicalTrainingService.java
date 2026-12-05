package com.aneto.registo_horas_service.planos.service;



import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;

import java.util.List;

public interface ClinicalTrainingService {
    TrainingPlanResponse generateClinicalPlan(UserProfileRequest userRequest, List<String> exerciciosAnteriores);
}