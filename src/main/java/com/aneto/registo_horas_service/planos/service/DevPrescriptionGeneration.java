package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Capacity;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoRegistoHelper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.persistence", havingValue = "true")
@RequiredArgsConstructor
public class DevPrescriptionGeneration {
    @org.springframework.beans.factory.annotation.Value("${training.prescription.v1-only:false}")
    private boolean v1Only;
    private final TrainingExecutionAuthorization authorization;
    private final ClinicalEligibilityService clinical;
    private final TrainingHistoryService history;
    private final TrainingProgressionService progression;
    private final PrescriptionOrchestrator orchestrator;
    private final ProtocolRegistry registry;
    private final OptPhasePolicy phasePolicy;
    private final PlanoService plans;
    private final PlanoRegistoHelper records;
    private final PlanoDbStorage storage;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseRepository exercises;
    private final EntityManager entityManager;

    @Transactional
    public PlanoResponseDTO assignDemoReviewer(UUID planId, UUID reviewerId, Authentication actor) {
        String administrator = authorization.requireIdentity(actor);
        if (!authorization.hasRole(actor, "ADMIN")) throw authorization.inaccessiblePlan();

        var current = authorization.loadPlan(planId, true);
        if (!current.isContaAssociada() || !("phase71/demo/" + planId).equals(current.getLink())
                || EstadoPedido.fromDescricao(current.getEstadoPedido()) != EstadoPedido.PENDENTE
                || storage.load(current.getLink()).filter(plan -> plan.getDeterministicPrescription() != null
                        && plan.getClinicalReview() == null).isEmpty()) {
            throw authorization.inaccessiblePlan();
        }
        String reviewer = reviewerId.toString();
        if (reviewer.equals(current.getEspecialista())) return current;
        if (!"Sem Especialista".equals(current.getEspecialista())) throw authorization.inaccessiblePlan();

        boolean eligible = !entityManager.createNativeQuery("""
                SELECT 1 FROM auth.tb_users
                WHERE public_id = :reviewer AND enabled AND CAST(role AS text) = 'ESPECIALISTA'
                """).setParameter("reviewer", reviewerId).getResultList().isEmpty();
        if (!eligible) throw authorization.inaccessiblePlan();

        var update = com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO.builder()
                .nomeAluno(current.getNomeAluno()).objetivo(current.getObjetivo()).especialista(reviewer)
                .estadoPlano(com.aneto.registo_horas_service.planos.enums.EstadoPlano.valueOf(current.getEstadoPlano()))
                .estadoPedido(EstadoPedido.PENDENTE).link(current.getLink()).recommended(current.getRecommended())
                .semanaCiclo(current.getSemanaCiclo()).deload(current.isDeload()).contaAssociada(true).build();
        plans.updatePlano(planId.toString(), update);
        org.slf4j.LoggerFactory.getLogger(DevPrescriptionGeneration.class)
                .info("dev_plan_reviewer_assigned plan={} actor={} reviewer={}", planId, administrator, reviewer);
        return plans.getByPlanoById(planId);
    }

    @Transactional
    public PlanoResponseDTO reserve(UserProfileRequest request, String owner, String key, String planId, Authentication actor) {
        var existing = authorizedPlan(owner, planId, actor, true);
        var context = intake(request, actor, existing);
        if (existing != null && processing(existing)) return existing;
        var rule = registry.require(context.protocolId());
        if (context.requestedDays() < rule.weeklyFrequency().min()) throw refused("INSUFFICIENT_AVAILABLE_DAYS");
        if (!context.readiness().observedPreparation().containsAll(rule.preparation())) throw refused("REVIEW_REQUIRED");
        if (!rule.goals().contains(context.readiness().goal())) throw refused("GOAL_PROTOCOL_MISMATCH");
        var now = Instant.now();
        var subject = existing == null && !owner.equals(actor.getName())
                ? plans.findAtivoAndConcluidoByUsername(owner).orElseThrow(authorization::inaccessiblePlan) : existing;
        var screened = progression.screeningContext(context, now, history.recentForPrescription(subject, actor, now));
        var issues = phasePolicy.preparationIssues(rule, screened.readiness());
        if (!issues.isEmpty()) throw refused("REVIEW_REQUIRED: " + String.join(", ", issues));
        if (orchestrator.currentCandidates(screened).size() < rule.sequence().size())
            throw refused("INSUFFICIENT_ELIGIBLE_EXERCISES");
        return records.upsert(owner, existing == null ? creationProfile(request) : request, key, planId, week(existing), false,
                EstadoPedido.A_PROCESSAR, null, specialist(actor));
    }

    @Transactional
    public TrainingPlanResponse generate(UserProfileRequest request, String owner, String key, String planId,
                                         Authentication actor, boolean background) {
        var current = authorizedPlan(owner, planId, actor, true);
        if (current != null) {
            if (background && !processing(current)) {
                return storage.load(key).orElseThrow(() -> refused("GENERATION_NOT_RESERVED"));
            }
            if (!background && processing(current)) throw refused("GENERATION_ALREADY_RUNNING");
            if (!Objects.equals(current.getLink(), key)) throw authorization.inaccessiblePlan();
        }
        var context = intake(request, actor, current);
        var now = Instant.now();
        var historyPlan = current == null && !owner.equals(actor.getName())
                ? plans.findAtivoAndConcluidoByUsername(owner).orElseThrow(authorization::inaccessiblePlan)
                : current;
        var sessions = history.recentForPrescription(historyPlan, actor, now);
        var evaluation = progression.evaluateAuthorizedHistory(null, context, now, sessions);
        var generated = evaluation.preview().prescription();
        if (generated.plan() == null) throw refused(generated.status() + ": " + String.join(", ", generated.issues()));

        var ids = generated.plan().sessions().stream().flatMap(session -> session.blocks().stream())
                .flatMap(block -> block.items().stream()).map(item -> item.dose().exerciseId())
                .distinct().sorted().toList();
        for (Long id : ids) {
            var row = metadata.findById(id).orElseThrow(() -> refused("CATALOG_REVISION_CHANGED"));
            entityManager.refresh(row, LockModeType.PESSIMISTIC_READ);
        }
        var checked = orchestrator.validateManual(evaluation.context(), generated.plan());
        if (checked.plan() == null) throw refused("CATALOG_OR_PRESCRIPTION_CHANGED");
        var result = new Result(checked.status(), checked.plan(), checked.sessionSeconds(), checked.sessionDuration(),
                checked.muscleVolume(), generated.selection(), checked.issues());

        request.setStudentUsername(owner);
        var response = TrainingPlanResponse.builder().isExistingPlan(true).userProfile(request)
                .primaryObjective(request.getObjective()).summary(registry.require(context.protocolId()).label() + TrainingQuality.guidance(evaluation.context(), result))
                .validationStatus("VALIDACAO_TECNICA").reviewRequiredForEdits(true)
                .deterministicPrescription(result).plan(toClassic(result, ids, evaluation.context())).build();
        var quality = TrainingQuality.assess(result, orchestrator.currentCandidates(evaluation.context()));
        if (v1Only && !quality.gaps().isEmpty()) throw refused("V1_INCOMPLETE_COVERAGE: " + String.join(", ", quality.gaps()));
        if (!quality.gaps().isEmpty()) response.setSummary(response.getSummary() + " · Cobertura incompleta: " + String.join(", ", quality.gaps()));
        var createProfile = creationProfile(request);
        storage.save(key, response);
        records.upsert(owner, current == null ? createProfile : request, key, planId, week(current),
                false, EstadoPedido.PENDENTE, null, specialist(actor));
        return response;
    }

    @Transactional
    public void fail(UserProfileRequest request, String owner, String key, String planId, Authentication actor, String error) {
        var current = authorizedPlan(owner, planId, actor, true);
        if (current != null && processing(current) && Objects.equals(key, current.getLink())) {
            records.upsert(owner, request, key, planId, week(current), false, EstadoPedido.ERRO, error, null);
        }
    }

    private PlanoResponseDTO authorizedPlan(String owner, String id, Authentication actor, boolean lock) {
        String actorId = authorization.requireIdentity(actor);
        if (!UUID.fromString(owner).toString().equals(owner)) throw authorization.inaccessiblePlan();
        if (id == null || id.isBlank()) {
            if (!owner.equals(actorId)) {
                var assigned = plans.findAtivoAndConcluidoByUsername(owner).orElseThrow(authorization::inaccessiblePlan);
                if (!authorization.isAssignedSpecialist(assigned, actor)) throw authorization.inaccessiblePlan();
            }
            return null;
        }
        var plan = authorization.loadPlan(UUID.fromString(id), lock);
        if (!plan.isContaAssociada() || !owner.equals(plan.getNomeAluno())
                || (!owner.equals(actorId) && !authorization.isAssignedSpecialist(plan, actor))) {
            throw authorization.inaccessiblePlan();
        }
        return plan;
    }

    public enum Operation { EDIT, SUBSTITUTE, IMPORT }
    public record Option(long id, long revision, String name) {}

    @Transactional(readOnly = true)
    public List<Option> options(UUID id, Authentication actor) {
        authorization.requireSpecialist(actor);
        var current = authorization.loadPlan(id, false);
        if (!current.isContaAssociada() || !authorization.isAssignedSpecialist(current, actor))
            throw authorization.inaccessiblePlan();
        var stored = storage.load(current.getLink()).orElseThrow(authorization::inaccessiblePlan);
        if (stored.getDeterministicPrescription() == null) throw authorization.inaccessiblePlan();
        var now = Instant.now();
        var evaluation = progression.evaluateAuthorizedHistory(null, intake(stored.getUserProfile(), actor, current), now,
                history.recentForPrescription(current, actor, now));
        if (evaluation.preview().prescription().plan() == null) throw refused("PRESCRIPTION_UNAVAILABLE");
        return orchestrator.currentCandidates(evaluation.context()).values().stream()
                .map(row -> new Option(row.id(), row.revision(), row.name())).sorted(Comparator.comparingLong(Option::id)).toList();
    }
    public record Revision(@jakarta.validation.constraints.NotNull Operation operation,
                           @jakarta.validation.constraints.NotNull @jakarta.validation.Valid Plan expected,
                           @jakarta.validation.constraints.NotNull @jakarta.validation.Valid Plan proposed) {}

    @Transactional
    public TrainingPlanResponse revise(UUID id, Revision change, Authentication actor) {
        authorization.requireSpecialist(actor);
        var current = authorization.loadPlan(id, true);
        if (!current.isContaAssociada() || !authorization.isAssignedSpecialist(current, actor)
                || !Set.of(EstadoPedido.PENDENTE, EstadoPedido.FINALIZADO)
                    .contains(EstadoPedido.fromDescricao(current.getEstadoPedido()))) throw authorization.inaccessiblePlan();
        var stored = storage.load(current.getLink()).orElseThrow(authorization::inaccessiblePlan);
        var previous = stored.getDeterministicPrescription();
        if (previous == null || !change.expected().equals(previous.plan()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "STALE_PRESCRIPTION");
        var next = change.proposed();
        validateChange(change);
        var profile = stored.getUserProfile();
        var now = Instant.now();
        var evaluation = progression.evaluateAuthorizedHistory(null, intake(profile, actor, current), now,
                history.recentForPrescription(current, actor, now));
        if (evaluation.preview().prescription().plan() == null) throw refused("PRESCRIPTION_UNAVAILABLE");
        var ids = next.sessions().stream().flatMap(s -> s.blocks().stream()).flatMap(b -> b.items().stream())
                .map(i -> i.dose().exerciseId()).distinct().sorted().toList();
        for (Long key : ids) {
            var row = metadata.findById(key).orElseThrow(() -> refused("UNKNOWN_EXERCISE"));
            entityManager.refresh(row, LockModeType.PESSIMISTIC_READ);
        }
        var result = orchestrator.validateManual(evaluation.context(), next);
        if (result.plan() == null) throw refused(String.join(", ", result.issues()));
        var quality = TrainingQuality.assess(result, orchestrator.currentCandidates(evaluation.context()));
        if (v1Only && !quality.gaps().isEmpty()) throw refused("V1_INCOMPLETE_COVERAGE: " + String.join(", ", quality.gaps()));
        stored.setSummary(registry.require(evaluation.context().protocolId()).label() + TrainingQuality.guidance(evaluation.context(), result)
                + (quality.gaps().isEmpty() ? "" : " · Cobertura incompleta: " + String.join(", ", quality.gaps())));
        stored.setPlan(toClassic(result, ids, evaluation.context()));
        stored.setDeterministicPrescription(result);
        stored.setClinicalReview(null);
        stored.setReviewRequiredForEdits(true);
        stored.setValidationStatus("VALIDACAO_TECNICA");
        storage.save(current.getLink(), stored);
        plans.markReviewedRevisionPending(id);
        return stored;
    }

    static void validateChange(Revision change) {
        var before = change.expected();
        var after = change.proposed();
        if (before.equals(after)) throw refused("UNCHANGED_PRESCRIPTION");
        if (!before.protocolVersion().equals(after.protocolVersion()) || !before.policyVersion().equals(after.policyVersion()))
            throw refused("POLICY_VERSION_MISMATCH");
        if (change.operation() == Operation.IMPORT) return;
        if (before.sessions().size() != after.sessions().size()) throw refused("SESSION_COUNT_CHANGED");
        int replacements = 0;
        for (int s = 0; s < before.sessions().size(); s++) {
            var left = before.sessions().get(s);
            var right = after.sessions().get(s);
            if (left.day() != right.day() || left.blocks().size() != right.blocks().size()) throw refused("SESSION_CHANGED");
            for (int b = 0; b < left.blocks().size(); b++) {
                var a = left.blocks().get(b);
                var z = right.blocks().get(b);
                if (a.purpose() != z.purpose() || a.items().size() != z.items().size()) throw refused("BLOCK_CHANGED");
                for (int i = 0; i < a.items().size(); i++)
                    if (a.items().get(i).dose().exerciseId() != z.items().get(i).dose().exerciseId()) replacements++;
            }
        }
        if (replacements != (change.operation() == Operation.SUBSTITUTE ? 1 : 0)) throw refused("INVALID_REPLACEMENT_COUNT");
    }

    Context intake(UserProfileRequest profile, Authentication actor, PlanoResponseDTO existing) {
        clinical.requireAutomaticEligibility(profile, true);
        var input = profile.getPrescriptionIntake();
        if (input == null || input.goal() == null || input.availability() == null || input.equipment() == null
                || input.professionallyObservedPreparation() == null || profile.getAlunoTempId() != null
                || input.availability().size() < profile.getFrequencyPerWeek()) {
            throw refused("INCOMPLETE_PRESCRIPTION_INTAKE");
        }
        var power = input.observedPowerRevisions() == null ? Map.<Long, Long>of() : input.observedPowerRevisions();
        if (!input.professionallyObservedPreparation().isEmpty() || !power.isEmpty()) {
            authorization.requireSpecialist(actor);
            if (existing != null && !authorization.isAssignedSpecialist(existing, actor)) {
                throw authorization.inaccessiblePlan();
            }
        }
        var powerIssue = ExerciseEligibilityFilter.powerObservationIssue(profile.getProtocol(),
                input.professionallyObservedPreparation(), power, metadata);
        if (powerIssue.isPresent()) throw refused(powerIssue.get());
        var preferred = profile.getPreferredExerciseIds();
        if (preferred != null && (preferred.size() > 60 || preferred.stream().anyMatch(id -> id == null || id < 0)))
            throw refused("INVALID_PREFERENCES");
        var availability = input.availability();
        int cap = profile.getDurationPerSession() == null ? 90
                : com.aneto.registo_horas_service.planos.modelos.TrainingUtils.extrairMinutosTotais(profile.getDurationPerSession());
        if (availability.stream().anyMatch(day -> day == null || day.day() == null || day.minutes() < 20 || day.minutes() > Math.min(90, cap))
                || availability.stream().map(Availability::day).distinct().count() != availability.size()
                || input.equipment().stream().anyMatch(Objects::isNull)
                || input.professionallyObservedPreparation().stream().anyMatch(Objects::isNull)) {
            throw refused("INVALID_PRESCRIPTION_INTAKE");
        }
        var level = switch (profile.getExerciseHistory()) {
            case "sedentary", "beginner_0_6m", "return_long", "return_short" -> Level.LOW;
            case "intermediate_6_12m", "intermediate_1_2y" -> Level.MODERATE;
            case "advanced_2_5y", "elite_5y", "athlete" -> Level.HIGH;
            case null, default -> throw refused("UNKNOWN_TRAINING_EXPERIENCE");
        };
        var context = new Context(profile.getProtocol(),
                new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED, input.goal(),
                        Set.copyOf(input.professionallyObservedPreparation()), Capacity.INDEPENDENT, List.of()),
                level, input.initialRecovery(), Set.copyOf(input.equipment()), Set.of(), List.copyOf(availability),
                Set.of(), preferred == null ? Set.of() : Set.copyOf(preferred), Map.of(), Set.copyOf(power.keySet()), profile.getFrequencyPerWeek());
        if (v1Only && !TrainingQuality.v1Profile(context)) throw refused("V1_PROFILE_UNAVAILABLE");
        return context;
    }

    private List<TrainingDay> toClassic(Result result, List<Long> ids, Context context) {
        var catalogue = exercises.findAllById(ids).stream().collect(Collectors.toMap(Exercises::getId, row -> row));
        return result.plan().sessions().stream().map(session -> {
            List<TrainingExercise> items = new ArrayList<>();
            for (var block : session.blocks()) {
                for (int i = 0; i < block.items().size(); i++) {
                    var item = block.items().get(i);
                    var dose = item.dose();
                    var exercise = catalogue.get(dose.exerciseId());
                    if (exercise == null) throw refused("EXERCISE_REMOVED");
                    String tempo = switch (dose.tempo()) {
                        case CONTROLLED_421 -> "4-2-1";
                        case CONTROLLED_202 -> "2-0-2";
                        case CONTROLLED_FAST, EXPLOSIVE_INTENT -> "1-0-2";
                    };
                    int rest = i + 1 == block.items().size()
                            ? block.restAfterRoundSeconds() : block.restBetweenExercisesSeconds();
                    items.add(TrainingExercise.builder().order(items.size() + 1).exerciseId(exercise.getId())
                            .name(exercise.getName()).videoUrl(exercise.getVideoUrl())
                            .sets(Integer.toString(dose.sets())).reps(Integer.toString(dose.reps()))
                            .tempo(item.holdSeconds() > 0 ? item.holdSeconds() + "s" : tempo)
                            .rpe(block.purpose() == Purpose.WORK && item.holdSeconds() == 0 && dose.percent1rm() != null
                                    && dose.percent1rm() < 85 && dose.tempo() != ProtocolRegistry.Tempo.EXPLOSIVE_INTENT
                                    ? (context.recovery() == Recovery.REDUCED || context.experience() == com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level.LOW
                                        ? "até 7/10 (≥3 RIR estimadas)" : "até 8/10 (≥2 RIR estimadas)") : null)
                            .rest(rest + "s").intensity(block.purpose() == Purpose.CORE ? "Controlo técnico por lado" :
                                    dose.percent1rm() == null ? null : dose.percent1rm() + "% 1RM")
                            .build());
                }
            }
            String day = Character.toString('A' + result.plan().sessions().indexOf(session));
            return TrainingDay.builder().day(day).exercises(items).build();
        }).toList();
    }

    private static UserProfileRequest creationProfile(UserProfileRequest request) {
        return UserProfileRequest.builder().objective(request.getObjective()).build();
    }

    private String specialist(Authentication actor) {
        return authorization.hasRole(actor, "ESPECIALISTA") ? actor.getName() : null;
    }

    private static boolean processing(PlanoResponseDTO plan) {
        return EstadoPedido.fromDescricao(plan.getEstadoPedido()) == EstadoPedido.A_PROCESSAR;
    }

    private static int week(PlanoResponseDTO plan) {
        return plan == null ? 1 : Math.max(1, plan.getSemanaCiclo());
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, reason);
    }
}
