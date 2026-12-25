package com.aneto.registo_horas_service.planos.service;



import com.aneto.registo_horas_service.planos.dto.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.ExerciseHistoryResponse;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;

import java.util.List;
import java.util.Optional;

public interface TrainingPlanService {

    Optional<TrainingPlanResponse> loadFromS3(String key);

    void saveToS3(String key, TrainingPlanResponse plan);

    TrainingPlanResponse getOrGeneratePlan(UserProfileRequest request, String username, String planId);

    void updatePlan(TrainingPlanResponse plan, String username, String planId);
    PlanoResponseDTO createReviewedPlan(TrainingPlanResponse plan, String reviewer);
    void publishReviewedPlan(TrainingPlanResponse plan, String reviewer, String planId);


    void saveProgressLogs(List<ExerciseProgressLog> logs, String username, String planId);

    List<ExerciseHistoryResponse> getProgressLogs(String exerciseName, String username);

    void associateConfirmed(java.util.UUID planId, java.util.UUID clientId);
    void associarPlanoAConta(String planId, String novoUsername);


    PlanoResponseDTO submitRequest(UserProfileRequest profile, String client);

    PlanoResponseDTO iniciarGeracaoAssincrona(UserProfileRequest request, String username, String planId, String specialist);

    PlanoStatusResponse getStatusDoPlano(String planId);
}
