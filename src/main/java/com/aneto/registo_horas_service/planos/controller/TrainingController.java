package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.Snapshot;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.ExerciseHistoryResponse;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.GuideProgressRepository;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.planos.service.TrainingPlanService;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/training")
public class TrainingController {

    private static final String X_USER_ID = "X-User-Id";

    private final TrainingPlanService trainingPlanService;
    private final PlanoService planoService;
    private final GuideProgressRepository guideProgressRepository;
    private final WorkoutSessionRepository workoutSessionRepository;

    @PostMapping("/plan")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or (hasRole('ESTAGIARIO') or hasRole('USER') and #username == authentication.name)")
    public ResponseEntity<?> generatePlan(
            @RequestBody(required = false) UserProfileRequest request,
            @RequestHeader(X_USER_ID) String username,
            @RequestParam(value = "id", required = false) String planId) {

        long inicio = System.currentTimeMillis();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        log.info("[generatePlan] ENTRADA | header {}='{}' | auth.name='{}' | roles={} | planId='{}' | body presente? {}",
                X_USER_ID, username,
                auth != null ? auth.getName() : null,
                auth != null ? auth.getAuthorities() : null,
                planId,
                request != null);

        boolean temAlunoComConta = request != null
                && request.getStudentUsername() != null
                && !request.getStudentUsername().isBlank();

        if (temAlunoComConta) {
            username = request.getStudentUsername();
        } else if (request != null) {
            request.setStudentUsername(null);
            if (planId != null && !planId.isBlank()) {
                try {
                    PlanoResponseDTO planoExistente = planoService.getByPlanoById(UUID.fromString(planId));
                    request.setAlunoTempId(
                            planoExistente != null && planoExistente.getAlunoTempId() != null
                                    ? planoExistente.getAlunoTempId()
                                    : UUID.randomUUID().toString()
                    );
                } catch (Exception e) {
                    log.warn("[generatePlan] Erro a recuperar alunoTempId do plano {} — a gerar novo.", planId, e);
                    request.setAlunoTempId(UUID.randomUUID().toString());
                }
            } else {
                request.setAlunoTempId(UUID.randomUUID().toString());
            }
        }

        boolean pedidoDeGeracaoCompleto = request != null && trainingPlanService.isPedidoDeGeracaoCompleto(request);

        if (!pedidoDeGeracaoCompleto) {
            TrainingPlanResponse response = trainingPlanService.getOrGeneratePlan(request, username, planId);
            log.info("[generatePlan] RESULTADO | response {} | {} ms",
                    response == null ? "NULL" : "OK", System.currentTimeMillis() - inicio);
            if (response == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok(response);
        }

        PlanoResponseDTO planoIniciado = trainingPlanService.iniciarGeracaoAssincrona(request, username, planId);
        log.info("[generatePlan] Geração assíncrona iniciada | planId='{}' | {} ms",
                planoIniciado.getId(), System.currentTimeMillis() - inicio);
        return ResponseEntity.accepted().body(planoIniciado);
    }

    @GetMapping("/plan/{planId}/status")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PlanoStatusResponse> getPlanStatus(@PathVariable String planId) {
        PlanoStatusResponse status = trainingPlanService.getStatusDoPlano(planId);
        if (status == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(status);
    }

    @PutMapping("/plan")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or (hasRole('ESTAGIARIO') or hasRole('USER') and #username == authentication.name)")
    public ResponseEntity<?> updatePlan(
            @RequestBody TrainingPlanResponse plan,
            @RequestHeader(X_USER_ID) String username,
            @RequestParam(value = "id", required = false) String planId) {

        trainingPlanService.updatePlan(plan, username, planId);
        return ResponseEntity.ok(Map.of("message", "Plano atualizado com sucesso"));
    }

    @PutMapping("/plan/{planId}/associar-conta")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA')")
    public ResponseEntity<?> associarConta(
            @PathVariable String planId,
            @RequestParam String novoUsername) {

        trainingPlanService.associarPlanoAConta(planId, novoUsername);
        return ResponseEntity.ok(Map.of("message", "Plano associado ao aluno com sucesso"));
    }

    @GetMapping("/guide-progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public List<String> getGuideProgress(Authentication authentication) {
        return guideProgressRepository.findCompletedExercises(authentication.getName());
    }

    @PutMapping("/guide-progress/{exerciseId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<Void> saveGuideProgress(
            Authentication authentication,
            @PathVariable String exerciseId,
            @RequestBody GuideProgressRequest request) {
        if (request.completed() == null || !exerciseId.matches("[a-zA-Z0-9_-]{1,80}")) {
            return ResponseEntity.badRequest().build();
        }
        guideProgressRepository.setCompleted(authentication.getName(), exerciseId, request.completed());
        return ResponseEntity.noContent().build();
    }

    public record GuideProgressRequest(Boolean completed) {}

    @GetMapping("/workout-session/{planId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<Snapshot> getWorkoutSession(
            Authentication authentication, @PathVariable UUID planId, @RequestParam String day) {
        if (day.isBlank() || day.length() > 120) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.of(workoutSessionRepository.find(authentication.getName(), planId, day));
    }

    @PutMapping("/workout-session/{planId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<Map<String, Integer>> saveWorkoutSession(
            Authentication authentication, @PathVariable UUID planId, @RequestParam String day,
            @RequestBody WorkoutSessionRequest request) {
        JsonNode history = request.history();
        if (day.isBlank() || day.length() > 120 || request.revision() == null
                || request.revision() < 0 || request.revision() == Integer.MAX_VALUE
                || history == null || !history.isObject() || !history.path("completed").isArray()
                || (history.has("active") && !history.path("active").path("entries").isArray())) {
            return ResponseEntity.badRequest().build();
        }
        String payload = history.toString();
        if (!workoutSessionRepository.save(authentication.getName(), planId, day, request.revision(), payload)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        return ResponseEntity.ok(Map.of("revision", request.revision() + 1));
    }

    public record WorkoutSessionRequest(Integer revision, JsonNode history) {}

    @PostMapping("/progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<?> saveProgress(
            @RequestBody List<TrainingExercise> logs,
            @RequestHeader(X_USER_ID) String username,
            @RequestParam(value = "planId", required = false) String planId) {

        trainingPlanService.saveProgressLogs(logs, username, planId);
        return ResponseEntity.ok(Map.of("message", "Progresso guardado com sucesso"));
    }

    @GetMapping("/progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<List<ExerciseHistoryResponse>> getProgress(
            @RequestParam String username,
            @RequestParam String exerciseName) {

        return ResponseEntity.ok(trainingPlanService.getProgressLogs(exerciseName, username));
    }
}