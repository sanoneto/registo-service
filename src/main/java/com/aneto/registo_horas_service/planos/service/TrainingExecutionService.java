package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseProgressLog;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class TrainingExecutionService {
    private final PlanoService plans;
    private final TrainingPlanService trainingPlans;
    private final TrainingExecutionAuthorization authorization;
    private final WorkoutSessionRepository sessions;
    private final TrainingHistoryService history;

    @Transactional
    public boolean saveSession(Authentication actor, UUID planId, String day, int revision, String payload) {
        String principal = authorization.requireIdentity(actor);
        TrainingPlanResponse plan = authorization.requireExecution(authorization.loadPlan(planId, true), actor);
        var prescribed = days(plan).filter(item -> day.equals(item.getDay())).findFirst();
        if (prescribed.isEmpty()) {
            throw new IllegalArgumentException("O dia indicado não pertence ao plano.");
        }
        JsonNode completed = null;
        if (plan.getDeterministicPrescription() != null) {
            var old = sessions.findSnapshot(principal, planId, day);
            if (old.map(com.aneto.registo_horas_service.planos.dto.Snapshot::revision).orElse(0) != revision) return false;
            completed = PrescriptionSessionContract.check(prescribed.orElseThrow(),
                    old.map(com.aneto.registo_horas_service.planos.dto.Snapshot::history).orElse("{\"completed\":[]}"), payload);
        }
        if (!sessions.save(principal, planId, day, revision, payload)) return false;
        if (completed != null) {
            recordCompletion(actor, planId, plan, prescribed.orElseThrow(), completed);
        }
        return true;
    }

    private void recordCompletion(Authentication actor, UUID planId, TrainingPlanResponse plan,
                                  TrainingDay day, JsonNode completed) {
        var revisions = new java.util.HashMap<Long, Long>();
        for (var session : plan.getDeterministicPrescription().plan().sessions())
            for (var block : session.blocks())
                for (var item : block.items())
                    revisions.put(item.dose().exerciseId(), item.dose().catalogRevision());

        var sets = new ArrayList<TrainingHistory.SetInput>();
        int index = 0;
        for (var exercise : day.getExercises()) {
            Long id = exercise.getExerciseId();
            if (id == null || !revisions.containsKey(id))
                throw new IllegalArgumentException("Exercicio sem revisao na prescricao.");
            for (int set = 1; set <= Integer.parseInt(exercise.getSets()); set++) {
                var result = completed.get(index++).path("result");
                boolean done = "recorded".equals(result.path("status").asText());
                String load = result.path("load").asText("");
                BigDecimal kg = done && !load.isEmpty() ? new BigDecimal(load.replace(',', '.')) : null;
                sets.add(new TrainingHistory.SetInput(id, revisions.get(id), set, kg,
                        done ? result.path("reps").intValue() : null, null, null, null,
                        null, null, null, done, null));
            }
        }
        // Server confirmation time. No inferred per-set timestamps, effort or clinical observations.
        var submission = new TrainingHistory.Submission(history.planVersion(planId, actor),
                day.getDay(), Instant.now(), sets, null);
        history.record(planId, UUID.randomUUID(), submission, actor);
    }

    @Transactional
    public void recordProgress(Authentication actor, UUID planId, List<ExerciseProgressLog> logs) {
        String principal = authorization.requireIdentity(actor);
        TrainingPlanResponse plan = authorization.requireExecution(authorization.loadPlan(planId, true), actor);
        var exerciseNames = days(plan).filter(day -> day.getExercises() != null)
                .flatMap(day -> day.getExercises().stream()).filter(Objects::nonNull).map(TrainingExercise::getName)
                .filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        if (logs == null || logs.isEmpty() || logs.stream().anyMatch(log ->
                log == null || log.getExerciseName() == null || !exerciseNames.contains(log.getExerciseName()))) {
            throw new IllegalArgumentException("O progresso deve referir exercícios do plano.");
        }
        trainingPlans.saveProgressLogs(logs, principal, planId.toString());
    }

    @Transactional
    public PlanoResponseDTO updateMetadata(UUID id, PlanoRequestDTO request, Authentication actor) {
        var saved = authorization.loadPlan(id, true);
        authorization.requirePublisher(saved, actor);
        if (!Objects.equals(saved.getLink(), request.getLink())
                || !Objects.equals(saved.getNomeAluno(), request.getNomeAluno())
                || !Objects.equals(saved.getEspecialista(), request.getEspecialista())
                || saved.isContaAssociada() != request.isContaAssociada()
                || !Objects.equals(saved.getAlunoTempId(), request.getAlunoTempId())) {
            throw new AccessDeniedException("A titularidade, o especialista e o conteúdo usam os percursos próprios.");
        }
        boolean prescriptionChanged = !Objects.equals(saved.getObjetivo(), request.getObjetivo())
                || saved.getSemanaCiclo() != request.getSemanaCiclo() || saved.isDeload() != request.isDeload();
        if (prescriptionChanged && authorization.requiresClinicalReview(saved)) {
            throw new IllegalArgumentException("Altere a prescrição no editor de treino para voltar a validá-la.");
        }
        if (request.getEstadoPedido() == EstadoPedido.FINALIZADO) {
            if (!"FINALIZADO".equals(saved.getEstadoPedido()) || !saved.isContaAssociada()
                    || !"ATIVO".equals(saved.getEstadoPlano()) && request.getEstadoPlano()==com.aneto.registo_horas_service.planos.enums.EstadoPlano.ATIVO)
                throw new AccessDeniedException("Use a ação de ativação do plano.");
            authorization.requirePublishable(saved);
        }
        plans.updatePlano(id.toString(), request);
        return plans.getByPlanoById(id);
    }

    @Transactional
    public PlanoResponseDTO reactivate(UUID id, int months, Authentication actor) {
        var plan = authorization.loadPlan(id, true);
        authorization.requirePublisher(plan, actor);
        if (PlanLifecycleService.expired(plan,PlanLifecycleService.today()) || !plan.isContaAssociada())
            throw new AccessDeniedException("Reveja a associação e o prazo de treino.");
        authorization.requirePublishable(plan);
        return plans.reativarPlanoAposPagamento(id, months);
    }

    @Transactional
    public PlanoResponseDTO claim(UUID id, String requestedStatus, Authentication actor) {
        String principal = authorization.requireIdentity(actor);
        var plan = authorization.loadPlan(id, true);
        String assigned = plan.getEspecialista();
        if (assigned != null && !assigned.isBlank() && !"Sem Especialista".equals(assigned)) {
            authorization.requirePublisher(plan, actor);
            // Accept a repeat claim without reassigning the reviewer.
            return plan;
        }
        if (!authorization.hasRole(actor, "ADMIN")) {
            throw authorization.inaccessiblePlan();
        }
        if (!"PENDENTE".equals(plan.getEstadoPedido()) || !"A PROCESSAR".equals(requestedStatus))
            throw authorization.inaccessiblePlan();
        plans.changeOfProgress(id.toString(), principal, requestedStatus);
        return plans.getByPlanoById(id);
    }

    @Transactional
    public void editPrescription(UUID id, TrainingPlanResponse prescription, Authentication actor) {
        authorization.requirePlanAccess(authorization.loadPlan(id, true), actor);
        trainingPlans.updatePlan(prescription, actor.getName(), id.toString());
    }

    @Transactional
    public void associateAccount(UUID id, String username, Authentication actor) {
        var source = authorization.loadPlan(id, true);
        authorization.requirePublisher(source, actor);
        if (source.isContaAssociada()) throw authorization.inaccessiblePlan();
        var requested = username == null ? "" : username.strip();
        String account;
        try {
            var publicId = UUID.fromString(requested).toString();
            account = plans.resolveUsernameByPublicId(publicId).map(ignored -> publicId)
                    .orElseThrow(authorization::inaccessiblePlan);
        } catch (IllegalArgumentException ex) {
            account = plans.resolveUserPublicIdByUsername(requested).orElseThrow(authorization::inaccessiblePlan);
        }
        if (!java.util.Set.of("PENDENTE","FINALIZADO").contains(source.getEstadoPedido()))
            throw authorization.inaccessiblePlan();
        trainingPlans.associarPlanoAConta(id.toString(), account);
        org.slf4j.LoggerFactory.getLogger(TrainingExecutionService.class)
                .info("training_plan_account_association plan={} actor={} account={}", id, actor.getName(), account);
    }

    @Transactional
    public void delete(UUID id, Authentication actor) {
        authorization.requirePublisher(authorization.loadPlan(id, true), actor);
        plans.deletePlano(id);
    }

    private Stream<TrainingDay> days(TrainingPlanResponse plan) {
        return Stream.concat(plan.getPlan() == null ? Stream.empty() : plan.getPlan().stream(),
                plan.getClinicalPlan() == null ? Stream.empty() : plan.getClinicalPlan().stream()
                        .filter(Objects::nonNull).map(day -> new TrainingDay(day.getDay(), day.getExercises())))
                .filter(Objects::nonNull);
    }
}
