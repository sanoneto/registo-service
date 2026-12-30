package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.Snapshot;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import org.springframework.security.access.AccessDeniedException;
import com.aneto.registo_horas_service.planos.dto.ExerciseProgressLog;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.ExerciseHistoryResponse;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.GuideProgressRepository;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.planos.service.TrainingPlanService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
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

import java.util.Arrays;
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

    private final TrainingExecutionService execution;
    private final TrainingExecutionAuthorization executionAuthorization;
    private final com.aneto.registo_horas_service.planos.service.TrainingRights rights;

    @PostMapping("/plan")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('ESTAGIARIO') or hasRole('USER')")
    public ResponseEntity<?> generatePlan(
            @RequestHeader(value="Idempotency-Key",required=false) UUID command,
            @RequestBody(required = false) UserProfileRequest request,
            @RequestHeader(value = X_USER_ID, required = false) String username,
            @RequestParam(value = "id", required = false) String planId) {

        long inicio = System.currentTimeMillis();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        var existing = executionAuthorization.requirePlanAccess(planId, auth);
        if (existing != null && request != null) executionAuthorization.requirePublisher(existing, auth);
        boolean client = executionAuthorization.hasRole(auth, "USER") || executionAuthorization.hasRole(auth, "ESTAGIARIO");
        if (request != null && !client && !executionAuthorization.hasRole(auth, "ESPECIALISTA")) {
            throw executionAuthorization.inaccessiblePlan();
        }
        if (request != null && request.getRequestedSpecialistId() != null
                && (!client || existing != null || !planoService.eligibleSpecialist(request.getRequestedSpecialistId()))) {
            throw executionAuthorization.inaccessiblePlan();
        }
        if (request != null && client) {
            request.setStudentName(null);
            request.setAlunoTempId(null);
        }
        username = executionAuthorization.requireIdentity(auth);
        if (request != null && request.getStudentUsername() != null
                && !request.getStudentUsername().isBlank()
                && !executionAuthorization.matchesActor(request.getStudentUsername(), auth) && !executionAuthorization.canManagePlans(auth)) {
            throw new AccessDeniedException("Não pode prescrever para outro aluno.");
        }

        if (request != null && !executionAuthorization.canManagePlans(auth)) {
            request.setStudentUsername(auth.getName());
        }
        if (request != null && planId != null && !planId.isBlank()
                && request.getStudentUsername() != null && !request.getStudentUsername().isBlank()) {
            PlanoResponseDTO stored = planoService.getByPlanoById(UUID.fromString(planId));
            if (!stored.isContaAssociada() || !executionAuthorization.ownsPlan(stored, request.getStudentUsername())) {
                throw new IllegalArgumentException("Use a associação de conta para alterar o praticante deste plano.");
            }
        }

        boolean temAlunoComConta = request != null
                && request.getStudentUsername() != null
                && !request.getStudentUsername().isBlank();

        if (request != null && request.privateRecipient()) {
            if (planId != null && !planId.isBlank()) throw executionAuthorization.inaccessiblePlan();
            executionAuthorization.prepareRecipient(request, auth);
        } else if (temAlunoComConta) {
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

        if (request == null) {
            if (planId==null || planId.isBlank()) throw executionAuthorization.inaccessiblePlan();
            TrainingPlanResponse response = trainingPlanService.getOrGeneratePlan(request, username, planId);
            log.info("[generatePlan] RESULTADO | response {} | {} ms",
                    response == null ? "NULL" : "OK", System.currentTimeMillis() - inicio);
            if (response == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok(response);
        }

        com.aneto.registo_horas_service.planos.modelos.WeeklyRules.validate(request);
        UUID subject=existing!=null ? existing.getClienteId()
                : (client || temAlunoComConta) ? UUID.fromString(username) : null;
        if (existing!=null && existing.isContaAssociada() && subject==null)
            throw executionAuthorization.inaccessiblePlan();
        PlanoResponseDTO planoIniciado = subject!=null
                ? rights.submit(request,subject,existing==null?null:UUID.fromString(planId),command,auth)
                : trainingPlanService.iniciarGeracaoAssincrona(request, username, planId,
                executionAuthorization.hasRole(auth, "ESPECIALISTA") ? auth.getName() : null);
        log.info("[generatePlan] Geração assíncrona iniciada | planId='{}' | {} ms",
                planoIniciado.getId(), System.currentTimeMillis() - inicio);
        if (client) return ResponseEntity.accepted().body(Map.of("id", planoIniciado.getId(), "requestAccepted", true));
        return ResponseEntity.accepted().body(planoIniciado);
    }

    @GetMapping("/plan/{planId}/status")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PlanoStatusResponse> getPlanStatus(@PathVariable String planId, Authentication authentication) {
        var access = executionAuthorization.requirePlanRead(planId, authentication);
        PlanoStatusResponse status = trainingPlanService.getStatusDoPlano(planId);
        if (status == null) {
            return ResponseEntity.notFound().build();
        }
        if (status.getPlano() != null && !executionAuthorization.hasRole(authentication, "ADMIN")
                && !executionAuthorization.isAssignedSpecialist(access, authentication)
                && !(access.isContaAssociada() && authentication.getName().equals(access.getNomeAluno()))) {
            status.getPlano().setLegacyReadOnly(true);
        }
        if (status.getPlano()!=null) {
            status.getPlano().setPersonalSessionEligible(executionAuthorization.isOwner(access, authentication));
            status.getPlano().setExecutionEligible(!status.getPlano().isLegacyReadOnly()
                    && executionAuthorization.eligibleSnapshot(access,authentication));
        }
        return ResponseEntity.ok(status);
    }

    @PutMapping("/plan")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ESPECIALISTA') or hasRole('ESTAGIARIO') or hasRole('USER')")
    public ResponseEntity<?> updatePlan(
            @RequestBody TrainingPlanResponse plan,
            @RequestHeader(value = X_USER_ID, required = false) String username,
            @RequestParam(value = "id", required = false) String planId) {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (planId == null || planId.isBlank()) throw new IllegalArgumentException("Indique o identificador do plano.");
        execution.editPrescription(UUID.fromString(planId), plan, auth);
        return ResponseEntity.ok(Map.of("message", "Plano atualizado com sucesso"));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> invalidRequest() {
        return ResponseEntity.badRequest().body(Map.of("message", "O pedido contém campos com um formato inválido."));
    }

    @ExceptionHandler({java.util.NoSuchElementException.class, jakarta.persistence.EntityNotFoundException.class})
    ResponseEntity<Void> planNotFound() {
        return ResponseEntity.notFound().build();
    }

    @GetMapping("/protocols")
    @PreAuthorize("isAuthenticated()")
    public List<ProtocolOption> getProtocols() {
        return Arrays.stream(TrainingProtocol.values())
                .map(protocol -> new ProtocolOption(protocol.getId(), protocol.getLabel()))
                .toList();
    }

    public record ProtocolOption(String id, String label) {}

    @PostMapping("/plan/clinical-review")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public ResponseEntity<PlanoResponseDTO> createReviewedPlan(
            @RequestBody TrainingPlanResponse plan, Authentication authentication) {
        executionAuthorization.requireIdentity(authentication);
        executionAuthorization.requireSpecialist(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(trainingPlanService.createReviewedPlan(plan, authentication.getName()));
    }

    @PutMapping("/plan/{planId}/clinical-review")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public ResponseEntity<Void> publishReviewedPlan(
            @PathVariable String planId, @RequestBody TrainingPlanResponse plan, Authentication authentication) {
        executionAuthorization.requireIdentity(authentication);
        executionAuthorization.requireSpecialist(authentication);
        PlanoResponseDTO stored = executionAuthorization.loadPlan(UUID.fromString(planId), false);
        if (TrainingExecutionAuthorization.privateDraft(stored) || !executionAuthorization.isAssignedSpecialist(stored, authentication)) {
            throw executionAuthorization.inaccessiblePlan();
        }
        trainingPlanService.publishReviewedPlan(plan, stored.getEspecialista(), planId);
        return ResponseEntity.noContent().build();
    }


    @GetMapping("/guide-progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public List<String> getGuideProgress(Authentication authentication) {
        return guideProgressRepository.findCompletedExercises(executionAuthorization.requireIdentity(authentication));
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
        guideProgressRepository.setCompleted(executionAuthorization.requireIdentity(authentication), exerciseId, request.completed());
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
        executionAuthorization.requireOwner(executionAuthorization.loadPlan(planId, false), authentication);
        return ResponseEntity.of(workoutSessionRepository.find(executionAuthorization.requireIdentity(authentication), planId, day));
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
        if (!execution.saveSession(authentication, planId, day, request.revision(), payload)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        return ResponseEntity.ok(Map.of("revision", request.revision() + 1));
    }

    public record WorkoutSessionRequest(Integer revision, JsonNode history) {}

    @PostMapping("/progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<?> saveProgress(
            @RequestBody List<ExerciseProgressLog> logs,
            Authentication authentication,
            @RequestParam(required = false) UUID planId) {
        if (planId == null) throw new IllegalArgumentException("Indique o identificador do plano.");
        execution.recordProgress(authentication, planId, logs);
        return ResponseEntity.ok(Map.of("message", "Progresso guardado com sucesso"));
    }

    @GetMapping("/progress")
    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    public ResponseEntity<List<ExerciseHistoryResponse>> getProgress(
            @RequestParam String username,
            @RequestParam String exerciseName, Authentication authentication) {
        String principal = executionAuthorization.requireIdentity(authentication);
        if (!executionAuthorization.matchesActor(username, authentication)) {
            throw new AccessDeniedException("O histórico não pertence ao utilizador.");
        }
        return ResponseEntity.ok(trainingPlanService.getProgressLogs(exerciseName, principal));
    }
}
