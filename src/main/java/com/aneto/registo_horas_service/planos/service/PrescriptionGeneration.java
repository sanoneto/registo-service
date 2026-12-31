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
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;

@RequiredArgsConstructor
public class PrescriptionGeneration {
    @org.springframework.beans.factory.annotation.Value("${training.guided.new-plans:false}")
    private boolean guidedNewPlans;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private HybridTrainingPolicy hybrid;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private FitnessRoutes fitness;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private ExternalObservationPolicy externalPolicy;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private CommercialSimulation simulation;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private ControlledAiPersonalizationService personalization;
    @org.springframework.beans.factory.annotation.Value("${training.prescription.v1-only:false}")
    private boolean v1Only;
    private boolean v1() { return v1Only && !FitnessScope.active(); }
    private int marginPercent=7;
    @org.springframework.beans.factory.annotation.Value("${training.prescription.operational-margin-percent:7}")
    void setMarginPercent(int value) {
        if(value<5 || value>10) throw new IllegalArgumentException("Margem operacional entre 5 e 10%");
        marginPercent=value;
    }

    @org.springframework.beans.factory.annotation.Value("${training.prescription.commercial:false}")
    private boolean commercial;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private CatalogInsights insights;
    private ResponseStatusException insufficient(String id, Context context, String reason){
        if(insights!=null)insights.failure(id,context,reason,orchestrator.currentCandidates(context));
        return refused(reason);
    }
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
    private final BodyTimeline timeline;

    private List<com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session> checkedHistory(
            PlanoResponseDTO subject, Authentication actor, Instant now) {
        var sessions = history.recentForPrescription(subject, actor, now);
        if (commercial && sessions.stream().flatMap(session -> session.details().sets().stream())
                .anyMatch(set -> !(!FitnessScope.active() ? CommercialPrescriptionConfiguration.RELEASE_IDS : fitness.ids()).contains(set.observation().exerciseId())))
            throw refused("V1_HISTORY_REQUIRES_REVIEW");
        return sessions;
    }

    public record PhaseOption(String protocol, String label, boolean eligible, String reason,
                              int candidates, List<String> gaps, int sessions) {}
    public record Recommendation(String recommended, String rationale, List<PhaseOption> phases, FitnessPreview preview) {
        public Recommendation(String recommended, String rationale, List<PhaseOption> phases) {
            this(recommended, rationale, phases, null);
        }
    }

    // Advisory only. No executable plan, exercise IDs or entitlement are issued here.
    public record FitnessPreview(int requested, boolean complementary, boolean reduced, List<DayDose> days,
                                 List<TrainingPlanResponse.Week> weeks) {
        FitnessPreview withReview(TrainingPlanResponse.HybridReview review) {
            return new FitnessPreview(requested, complementary, reduced, days, List.copyOf(review.weeks()));
        }
    }
    public record DayDose(java.time.DayOfWeek day, int seconds, int availableMinutes, int sets,
                          Integer minPercent, Integer maxPercent) {}

    static FitnessPreview preview(Context context, Result result, boolean complementary, RecoveryPolicy.State state) {
        int requested = context.requestedDays();
        if (requested < 2 || requested > 6
                || (state == RecoveryPolicy.State.UNKNOWN && !context.readiness().assessedEntry())
                || state == RecoveryPolicy.State.SUSPEND || state == null || !result.issues().isEmpty())
            throw refused("REVIEW_REQUIRED");
        var days = new ArrayList<DayDose>();
        var seen = EnumSet.noneOf(java.time.DayOfWeek.class);
        for (var session : result.plan().sessions()) {
            int minutes = context.availability().stream().filter(a -> a.day() == session.day())
                    .mapToInt(Availability::minutes).min().orElse(0);
            int seconds = result.sessionSeconds().getOrDefault(session.day(), 0);
            if (!seen.add(session.day()) || seconds <= 0 || seconds > minutes * 60)
                throw refused("INSUFFICIENT_ELIGIBLE_EXERCISES_OR_SESSION_BUDGET");
            var doses = session.blocks().stream().flatMap(b -> b.items().stream()).map(Item::dose).toList();
            var load = doses.stream().map(d -> d.percent1rm()).filter(Objects::nonNull).toList();
            days.add(new DayDose(session.day(), seconds, minutes, doses.stream().mapToInt(d -> d.sets()).sum(),
                    load.isEmpty() ? null : Collections.min(load), load.isEmpty() ? null : Collections.max(load)));
        }
        if (days.size() < 2 || days.size() > requested) throw refused("REVIEW_REQUIRED");
        return new FitnessPreview(requested, complementary, context.recovery() == Recovery.REDUCED
                || state == RecoveryPolicy.State.REDUCED || state == RecoveryPolicy.State.DELOAD, List.copyOf(days), List.of());
    }

    public Map<String, Set<String>> goalOptions() {
        Map<String, Set<String>> options = new TreeMap<>();
        for (var rule : registry.rules()) {
            for (var goal : rule.goals()) {
                var observations = options.computeIfAbsent(goal.name(), k -> new TreeSet<>());
                rule.preparation().forEach(p -> observations.add(p.name()));
                observations.add("STABILITY_UNDER_LOAD");
            }
        }
        if (FitnessScope.policy(hybrid) != null) options.put("FAT_LOSS", Set.copyOf(options.get("GENERAL_FITNESS")));
        return options;
    }

    private static String phaseName(ProtocolRegistry.Rule rule) {
        return switch (rule.phase()) {
            case STABILIZATION_ENDURANCE -> "OPT 1 · Estabilização";
            case STRENGTH_ENDURANCE -> "OPT 2 · Resistência de força";
            case MUSCULAR_DEVELOPMENT -> "OPT 3 · Desenvolvimento muscular";
            case MAXIMAL_STRENGTH -> "OPT 4 · Força máxima";
            case POWER -> "OPT 5 · Potência";
        };
    }

    @Transactional(readOnly = true)
    public Recommendation recommend(UserProfileRequest request, String owner, Authentication actor) {
        try (var scope = new FitnessScope(fitness, request)) {
            authorizedPlan(owner, null, actor, false);
            var input = request.getPrescriptionIntake();
            if (input == null || input.goal() == null || request.getFrequencyPerWeek() == null)
                throw refused("INCOMPLETE_PRESCRIPTION_INTAKE");
            var now = Instant.now();
            var sessions = request.privateRecipient() ? List.<com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session>of() : creationHistory(owner, null, actor, now);
            FitnessPreview extension = null;
            boolean reduced = initialRecovery(request) == Recovery.REDUCED;
            var options = new ArrayList<PhaseOption>();
            for (var rule : registry.rules()) {
                String name = phaseName(rule);
                int count = 0;
                if (!rule.goals().contains(resistanceGoal(input.goal()))) {
                    options.add(new PhaseOption(rule.id(), name, false, "GOAL_MISMATCH", 0, List.of(), 0));
                    continue;
                }
                try {
                    var candidate = request.toBuilder().protocol(rule.id()).build();
                    var context = intake(candidate, actor, null, owner);
                    if (context.requestedDays() < rule.weeklyFrequency().min()) throw refused("INSUFFICIENT_AVAILABLE_DAYS");
                    if (FitnessScope.active()) {
                        var level = FitnessScope.current().id().equals("P7") ? Level.MODERATE : Level.HIGH;
                        if (context.experience() != level || !"nasm_hipertrofia".equals(rule.id())
                                || context.requestedDays() < 2 || context.requestedDays() > 6
                                || Boolean.TRUE.equals(request.getMaintenance())) throw refused("FITNESS_ROUTE_NOT_APPLICABLE");
                    }
                    var screened = progression.screeningContext(context, now, sessions);
                    reduced |= screened.recovery() == Recovery.REDUCED;
                    var issues = phasePolicy.preparationIssues(rule, screened.readiness());
                    if (!issues.isEmpty()) throw refused(issues.getFirst());
                    var available = orchestrator.currentCandidates(screened);
                    count = available.size();
                    if (count < rule.sequence().size()) throw refused("INSUFFICIENT_ELIGIBLE_EXERCISES");
                    var evaluation = evaluate(candidate, context, now, sessions);
                    var generated = evaluation.preview().prescription();
                    if (generated.plan() == null || FitnessScope.policy(hybrid) != null && !generated.issues().isEmpty()) throw refused(generated.issues().isEmpty() ?
                            generated.status().toString() : generated.issues().getFirst());
                    var result = orchestrator.validateManual(evaluation.context(), generated.plan());
                    if (result.plan() == null) throw refused("CATALOG_OR_PRESCRIPTION_CHANGED");
                    var quality = TrainingQuality.assess(result, orchestrator.currentCandidates(evaluation.context()));
                    if (quality.gaps().isEmpty()) requireCardio(candidate,evaluation.context(),result,evaluation.preview().recovery().state());
                    boolean valid = (!v1() && FitnessScope.policy(hybrid) == null) || quality.gaps().isEmpty();
                    if (valid && FitnessScope.active()) {
                        var state = evaluation.preview().recovery().state();
                        var effective = evaluation.context();
                        if (request.getCommercialGoal() != null || context.requestedDays() != 3 || reduced
                                || effective.recovery() != Recovery.NORMAL || state != RecoveryPolicy.State.READY
                                || !effective.highEffortIds().isEmpty() || result.plan().sessions().size() != 3) {
                            if (state == RecoveryPolicy.State.UNKNOWN && !sessions.isEmpty()) throw refused("INSUFFICIENT_OBSERVED_HISTORY");
                            var draft = preview(effective, result, request.getCommercialGoal() != null, state);
                            var review = FitnessScope.policy(hybrid).review(evaluation, rule, result,
                                    fatLoss(request) || request.getCommercialGoal() != null,
                                    Boolean.TRUE.equals(request.getMaintenance()), false,
                                    orchestrator.currentCandidates(effective).values(),
                                    weekPlan -> orchestrator.validateManual(effective, weekPlan));
                            extension = draft.withReview(review);
                            valid = false;
                        }
                    }
                    options.add(new PhaseOption(rule.id(), name, valid, valid ? "ELIGIBLE" : extension != null ? "PROFESSIONAL_REVIEW_REQUIRED" : "V1_INCOMPLETE_COVERAGE",
                            count, quality.gaps(), result.plan().sessions().size()));
                } catch (com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException ex) {
                    options.add(new PhaseOption(rule.id(), name, false, "REVIEW_REQUIRED", count, List.of(), 0));
                } catch (ResponseStatusException ex) {
                    if (ex.getStatusCode().value() != 422) throw ex;
                    String code = Objects.toString(ex.getReason(), "REVIEW_REQUIRED").split("[: ]")[0];
                    options.add(new PhaseOption(rule.id(), name, false,
                            code.matches("[A-Z_0-9]+") ? code : "REVIEW_REQUIRED", count, List.of(), 0));
                }
            }
            if (extension != null) {
                String reason = extension.reduced() ? "Recuperação limitada. Rever a frequência, o volume e a intensidade antes de progredir."
                        : "Distribuição limitada pelo tempo disponível, volume e intervalos de recuperação.";
                if (input.initialAssessment() != null) reason += " Avaliação inicial sem histórico recente. Confirmar a tolerância antes de progredir.";
                return new Recommendation(null, reason, options, extension);
            }
            var recommendation = choosePhase(options, input.goal().name(), reduced);
            if (recommendation.recommended() == null) return recommendation;
            var chosen = options.stream().filter(p -> p.protocol().equals(recommendation.recommended())).findFirst().orElseThrow();
            if (chosen.sessions() >= request.getFrequencyPerWeek()) return recommendation;
            String why = reduced ? "Recuperação reduzida: limitámos a frequência e a carga semanal."
                    : request.getFrequencyPerWeek() > registry.require(chosen.protocol()).weeklyFrequency().max()
                    ? "O pedido excede o intervalo configurado para a fase."
                    : "O motor não encontrou uma distribuição com mais dias que respeitasse os limites de carga, descanso e tempo. Para dividir a semana acima de quatro dias exige pelo menos dois blocos principais por sessão, sem acrescentar séries. É um critério interno, não um limite universal da fase.";
            return new Recommendation(chosen.protocol(), recommendation.rationale() + why, options);
        }
    }

    static Recommendation choosePhase(List<PhaseOption> options, String goal, boolean reduced) {
        // Prefer coverage, then specificity. Registry order is conservative for ties.
        var eligible = options.stream().filter(PhaseOption::eligible)
                .min(Comparator.comparingInt((PhaseOption p) -> p.gaps().size())
                    .thenComparingInt(p -> !reduced && "STRENGTH".equals(goal)
                            && "nasm_forca_maxima".equals(p.protocol()) ? 0 : 1));
        if (eligible.isEmpty()) return new Recommendation(null, "Nenhuma fase reúne as condições necessárias.", options);
        var best = eligible.get();
        var reason = switch (best.protocol()) {
            case "nasm_estabilizacao" -> "O trabalho de controlo e estabilidade é compatível com o objetivo indicado. ";
            case "nasm_resistencia_forca" -> "A preparação observada permite combinar força e estabilização. ";
            case "nasm_hipertrofia" -> "O trabalho de desenvolvimento muscular corresponde ao objetivo de hipertrofia. ";
            case "nasm_forca_maxima" -> "A técnica sob carga elevada e a preparação confirmada permitem priorizar a força máxima. ";
            case "nasm_potencia" -> "A preparação e as variantes observadas permitem combinar força e potência. ";
            default -> throw new IllegalStateException("Unknown phase");
        };
        reason += (reduced ? "Recuperação reduzida considerada. " : "Recuperação e preparação compatíveis. ")
                + best.candidates() + " exercícios elegíveis para " + best.sessions() + " sessões. ";
        if (options.stream().filter(PhaseOption::eligible).count() > 1)
            reason += "Entre as opções válidas, priorizou-se a cobertura muscular e, em caso de empate, "
                    + (!reduced && "STRENGTH".equals(goal) ? "a especificidade da força." : "a fase de base.");
        return new Recommendation(best.protocol(), reason, options);
    }

    @Transactional
    public PlanoResponseDTO reserve(UserProfileRequest request, String owner, String key, String planId, Authentication actor) {
        try (var scope = new FitnessScope(fitness, request)) {
            var existing = authorizedPlan(owner, planId, actor, true);
            var context = intake(request, actor, existing, owner);
            if (existing != null && processing(existing)) return existing;
            var rule = registry.require(context.protocolId());
            if (context.requestedDays() < rule.weeklyFrequency().min()) throw refused("INSUFFICIENT_AVAILABLE_DAYS");
            if (!context.readiness().observedPreparation().containsAll(rule.preparation())) throw refused("REVIEW_REQUIRED");
            if (!rule.goals().contains(context.readiness().goal())) throw refused("GOAL_PROTOCOL_MISMATCH");
            var now = Instant.now();
            var screened = progression.screeningContext(context, now, request.privateRecipient() ? List.of() : creationHistory(owner, existing, actor, now));
            var issues = phasePolicy.preparationIssues(rule, screened.readiness());
            if (!issues.isEmpty()) throw refused("REVIEW_REQUIRED: " + String.join(", ", issues));
            if (orchestrator.currentCandidates(screened).size() < rule.sequence().size())
                throw insufficient(planId,screened,"INSUFFICIENT_ELIGIBLE_EXERCISES");
            return records.upsert(owner, existing == null ? creationProfile(request) : request, key, planId, week(existing), false,
                    EstadoPedido.A_PROCESSAR, null, specialist(actor));
        }
    }

    @Transactional
    public TrainingPlanResponse generate(UserProfileRequest request, String owner, String key, String planId,
                                         Authentication actor, boolean background) {
        return generate(request,owner,key,planId,actor,background,planId==null || planId.isBlank());
    }

    @Transactional
    public TrainingPlanResponse generate(UserProfileRequest request, String owner, String key, String planId,
                                         Authentication actor, boolean background, boolean newPlan) {
        try (var scope = new FitnessScope(fitness, request)) {
            var current = authorizedPlan(owner, planId, actor, true);
            if (current != null) {
                if (background && !processing(current)) {
                    return storage.load(key).orElseThrow(() -> refused("GENERATION_NOT_RESERVED"));
                }
                if (!background && processing(current)) throw refused("GENERATION_ALREADY_RUNNING");
                if (!Objects.equals(current.getLink(), key)) throw authorization.inaccessiblePlan();
            }
            var context = intake(request, actor, current, owner);
            var now = Instant.now();
            var sessions = request.privateRecipient() ? List.<com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session>of() : creationHistory(owner, current, actor, now);
            var evaluation = evaluate(request, context, now, sessions);
            var generated = evaluation.preview().prescription();
            if (generated.plan() == null || FitnessScope.policy(hybrid) != null && !generated.issues().isEmpty()) {
                if(insights!=null)insights.failure(planId,evaluation.context(),generated.issues().isEmpty()?generated.status():generated.issues().getFirst(),orchestrator.currentCandidates(evaluation.context()));
                throw refused(generated.status() + ": " + String.join(", ", generated.issues()));
            }

            var route = !FitnessScope.active() ? null : fitness.select(evaluation.context(), evaluation.preview().recovery().state());
            if (route != null && (Boolean.TRUE.equals(request.getMaintenance()) || request.getCommercialGoal()!=null))
                throw refused("FITNESS_ROUTE_NOT_APPLICABLE");
            if (route != null && evaluation.context().weeklyGroups() != null
                    && !WeeklyFocus.issues(evaluation.context(), route.plan(), orchestrator.currentCandidates(evaluation.context())).isEmpty())
                throw refused("WEEKLY_FOCUS_INCOMPATIBLE");
            if(simulation!=null && simulation.active()){
                if(!v1() || personalization==null || !generated.issues().isEmpty()) throw refused("V1_REQUIRED");
                var outcome=personalization.personalize(evaluation.context(),generated,
                        com.aneto.registo_horas_service.planos.dto.AiPersonalization.Style.CONCISE,true,true);
                if(outcome.state()!=com.aneto.registo_horas_service.planos.dto.AiPersonalization.State.ACCEPTED)
                    throw refused("AI_GENERATION_REFUSED");
                generated=outcome.prescription();
            }
            if (v1() && generated.plan().sessions().size()!=request.getFrequencyPerWeek())
                throw refused("V1_FREQUENCY_MISMATCH");
            var selected = route == null ? generated.plan() : route.plan();
            var ids = selected.sessions().stream().flatMap(session -> session.blocks().stream())
                    .flatMap(block -> block.items().stream()).map(item -> item.dose().exerciseId())
                    .distinct().sorted().toList();
            for (Long id : ids) {
                var row = metadata.findById(id).orElseThrow(() -> refused("CATALOG_REVISION_CHANGED"));
                entityManager.refresh(row, LockModeType.PESSIMISTIC_READ);
            }
            // Approved snapshots already include the standard 5 + 3 minute allowance.
            // Keep all calculated approach sets and run the full validator against the current intake.
            var prepared = route == null ? SessionDurationCalculator.prepare(evaluation.context(), generated) : selected;
            var checked = orchestrator.validateManual(evaluation.context(), prepared);
            if (checked.plan() == null) throw refused("CATALOG_OR_PRESCRIPTION_CHANGED");
            var result = new Result(checked.status(), checked.plan(), checked.sessionSeconds(), checked.sessionDuration(),
                    checked.muscleVolume(), route == null ? generated.selection() : checked.selection(), checked.issues());

            requireCardio(request,evaluation.context(),result,evaluation.preview().recovery().state());
            request.setStudentUsername(request.privateRecipient() ? null : owner);
            var body = request.getBodyAssessment();
            if (body != null) {
                body.validate();
                if (body.professionalConfirmed() && specialist(actor) == null)
                    throw refused("PROFESSIONAL_CONFIRMATION_REQUIRED");
            }
            var response = TrainingPlanResponse.builder().isExistingPlan(true).userProfile(request)
                    .primaryObjective(request.getObjective()).summary(registry.require(context.protocolId()).label() + TrainingQuality.guidance(evaluation.context(), result))
                    .validationStatus("VALIDACAO_TECNICA").reviewRequiredForEdits(true)
                    .hybridReview(FitnessScope.policy(hybrid) == null ? null : FitnessScope.policy(hybrid).review(evaluation, registry.require(context.protocolId()),
                            result, fatLoss(request) || request.getCommercialGoal() != null, Boolean.TRUE.equals(request.getMaintenance()), false, orchestrator.currentCandidates(evaluation.context()).values(),
                            weekPlan -> orchestrator.validateManual(evaluation.context(),weekPlan)))
                    .deterministicPrescription(result).plan(toClassic(result, ids, evaluation.context())).build();
            if ((newPlan && guidedNewPlans) || evaluation.context().mainBlockDuration()) response.setSessionGuides(GuidedSessionPlanner.build(evaluation.context(),result,response.getPlan(),
                    registry.require(context.protocolId()).label(),orchestrator.currentCandidates(evaluation.context())));
            if (route != null) {
                route.verify(result,response.getHybridReview());
                fitness.verifyMedia(route);
            }
            if (body != null) {
                var longitudinal = request.privateRecipient() ? "" : timeline.guidance(UUID.fromString(owner),actor,body,sessions,
                        evaluation.context().recovery() == Recovery.REDUCED);
                response.setSummary(response.getSummary() + body.guidance() + longitudinal);
            }
            summarizeDuration(response,evaluation.context(),result,!Boolean.TRUE.equals(request.getMaintenance()));
            var quality = TrainingQuality.assess(result, orchestrator.currentCandidates(evaluation.context()));
            if ((v1() || FitnessScope.policy(hybrid) != null) && !quality.gaps().isEmpty())
                throw refused("V1_INCOMPLETE_COVERAGE: " + String.join(", ", quality.gaps()));
            if (!quality.gaps().isEmpty()) response.setSummary(response.getSummary() + " · Cobertura incompleta: " + String.join(", ", quality.gaps()));
            if(insights!=null)response.setSummary(response.getSummary()+insights.generated(planId,evaluation.context(),result,orchestrator.currentCandidates(evaluation.context())));
            if(request.getRoutine()!=null) response.setSummary(response.getSummary()+request.getRoutine().guidance());
            if(v1()){
                var preview=evaluation.preview();
                var step=preview.transition();
                var decisions=preview.recommendations().stream().map(TrainingProgressionService.Recommendation::decision)
                        .filter(d->ids.contains(d.exerciseId())).toList();
                String criteria=progression.criteria();
                response.setSummary(response.getSummary()+(context.mainBlockDuration() ? " Duração pedida para o trabalho principal. Reserve tempo adicional para preparação e retorno. " : " Margem operacional mínima de "+marginPercent+"%. ")+criteria);
                response.setProgressionSnapshot(new TrainingPlanResponse.ProgressionSnapshot(
                    criteria,
                    step.action().name(),step.reasons(),decisions));
            }
            var assessment = request.getPrescriptionIntake().initialAssessment();
            if (assessment!=null && assessment.external()!=null) {
                response.setExternalReview(new TrainingPlanResponse.ExternalReview(authorization.requireIdentity(actor),
                        owner, now, ExternalObservationPolicy.VERSION, request.getFitnessRoute()));
            }
            var createProfile = creationProfile(request);
            storage.save(key, response);
            records.upsert(owner, current == null ? createProfile : request, key, planId, week(current),
                    false, EstadoPedido.PENDENTE, null, specialist(actor));
            return response;
        }
    }

    @Transactional
    public void fail(UserProfileRequest request, String owner, String key, String planId, Authentication actor, String error) {
        var current = authorizedPlan(owner, planId, actor, true);
        if (current != null && processing(current) && Objects.equals(key, current.getLink())) {
            records.upsert(owner, request, key, planId, week(current), false, EstadoPedido.ERRO, error, null);
        }
    }

    private List<com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session> creationHistory(
            String owner, PlanoResponseDTO existing, Authentication actor, Instant now) {
        if (existing != null || owner.equals(authorization.requireIdentity(actor)))
            return checkedHistory(existing, actor, now);
        // A new-plan assignment alone never authorizes older records or the specialist's own history.
        return plans.findAtivoAndConcluidoByUsername(owner)
                .filter(p -> p.isContaAssociada() && owner.equals(p.getNomeAluno()))
                .filter(p -> authorization.isAssignedSpecialist(p, actor))
                .map(p -> checkedHistory(p, actor, now)).orElseGet(List::of);
    }

    private PlanoResponseDTO authorizedPlan(String owner, String id, Authentication actor, boolean lock) {
        String actorId = authorization.requireIdentity(actor);
        if (commercial && (!CommercialPrescriptionConfiguration.validSubject(actorId)
                || !CommercialPrescriptionConfiguration.validSubject(owner))) throw authorization.inaccessiblePlan();
        if (!UUID.fromString(owner).toString().equals(owner)) throw authorization.inaccessiblePlan();
        if (id == null || id.isBlank()) {
            if (!owner.equals(actorId)) {
                authorization.requireSpecialist(actor);
                if (!plans.canPrescribeFor(owner, actorId)) throw authorization.inaccessiblePlan();
            }
            return null;
        }
        var plan = authorization.loadPlan(UUID.fromString(id), lock);
        if (TrainingExecutionAuthorization.privateDraft(plan) && actorId.equals(owner)
                && authorization.isAssignedSpecialist(plan, actor)) return plan;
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
        if ((!current.isContaAssociada() && !TrainingExecutionAuthorization.privateDraft(current)) || !authorization.isAssignedSpecialist(current, actor))
            throw authorization.inaccessiblePlan();
        var stored = storage.load(current.getLink()).orElseThrow(authorization::inaccessiblePlan);
        try (var scope = new FitnessScope(fitness, stored.getUserProfile())) {
            if (stored.getDeterministicPrescription() == null) throw authorization.inaccessiblePlan();
            var now = Instant.now();
            var evaluation = evaluate(stored.getUserProfile(), intake(stored.getUserProfile(), actor, current), now,
                    TrainingExecutionAuthorization.privateDraft(current) ? List.of() : history.recentForPrescription(current, actor, now));
            if (evaluation.preview().prescription().plan() == null) throw refused("PRESCRIPTION_UNAVAILABLE");
            return orchestrator.currentCandidates(evaluation.context()).values().stream()
                    .map(row -> new Option(row.id(), row.revision(), row.name())).sorted(Comparator.comparingLong(Option::id)).toList();
        }
    }
    public record Revision(@jakarta.validation.constraints.NotNull Operation operation,
                           @jakarta.validation.constraints.NotNull @jakarta.validation.Valid Plan expected,
                           @jakarta.validation.constraints.NotNull @jakarta.validation.Valid Plan proposed) {}

    @Transactional
    public TrainingPlanResponse revise(UUID id, Revision change, Authentication actor) {
        return evaluateRevision(id,change,actor,true);
    }

    @Transactional(readOnly=true)
    public Map<java.time.DayOfWeek,com.aneto.registo_horas_service.planos.dto.Prescription.Duration> previewTimes(
            UUID id, Revision change, Authentication actor) {
        return evaluateRevision(id,change,actor,false).getDeterministicPrescription().sessionDuration();
    }

    private TrainingPlanResponse evaluateRevision(UUID id, Revision change, Authentication actor, boolean persist) {
        authorization.requireSpecialist(actor);
        var current = authorization.loadPlan(id, persist);
        if ((!current.isContaAssociada() && !TrainingExecutionAuthorization.privateDraft(current)) || !authorization.isAssignedSpecialist(current, actor)
                || !Set.of(EstadoPedido.PENDENTE, EstadoPedido.FINALIZADO)
                    .contains(EstadoPedido.fromDescricao(current.getEstadoPedido()))) throw authorization.inaccessiblePlan();
        var stored = storage.load(current.getLink()).orElseThrow(authorization::inaccessiblePlan);
        try (var scope = new FitnessScope(fitness, stored.getUserProfile())) {
            var previous = stored.getDeterministicPrescription();
            if (previous == null || !change.expected().equals(previous.plan()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "STALE_PRESCRIPTION");
            var next = change.proposed();
            if (FitnessScope.active() && persist && fitness.contains(previous.plan())) throw refused("FITNESS_REQUIRES_INDIVIDUAL_PRESCRIPTION");
            if (persist || !change.expected().equals(next)) validateChange(change);
            var profile = stored.getUserProfile();
            var now = Instant.now();
            var evaluation = evaluate(profile, intake(profile, actor, current), now,
                    TrainingExecutionAuthorization.privateDraft(current) ? List.of() : history.recentForPrescription(current, actor, now));
            if (evaluation.preview().prescription().plan() == null) throw refused("PRESCRIPTION_UNAVAILABLE");
            var ids = next.sessions().stream().flatMap(s -> s.blocks().stream()).flatMap(b -> b.items().stream())
                    .map(i -> i.dose().exerciseId()).distinct().sorted().toList();
            if (persist) for (Long key : ids) {
                var row = metadata.findById(key).orElseThrow(() -> refused("UNKNOWN_EXERCISE"));
                entityManager.refresh(row, LockModeType.PESSIMISTIC_READ);
            }
            var result = orchestrator.validateManual(evaluation.context(), next);
            if (result.plan() == null) throw refused(String.join(", ", result.issues()));
            var quality = TrainingQuality.assess(result, orchestrator.currentCandidates(evaluation.context()));
            if ((v1() || FitnessScope.policy(hybrid) != null) && !quality.gaps().isEmpty())
                throw refused("V1_INCOMPLETE_COVERAGE: " + String.join(", ", quality.gaps()));
            if (!persist) {
                return TrainingPlanResponse.builder().deterministicPrescription(result).build();
            }
            requireCardio(profile,evaluation.context(),result,evaluation.preview().recovery().state());
            stored.setSummary(registry.require(evaluation.context().protocolId()).label() + TrainingQuality.guidance(evaluation.context(), result)
                    + (quality.gaps().isEmpty() ? "" : " · Cobertura incompleta: " + String.join(", ", quality.gaps())));
            stored.setPlan(toClassic(result, ids, evaluation.context()));
            stored.setDeterministicPrescription(result);
            if (stored.getSessionGuides()!=null) stored.setSessionGuides(GuidedSessionPlanner.build(evaluation.context(),result,
                    stored.getPlan(),registry.require(evaluation.context().protocolId()).label(),orchestrator.currentCandidates(evaluation.context())));
            summarizeDuration(stored,evaluation.context(),result,false);
            stored.setHybridReview(FitnessScope.policy(hybrid) == null ? null : FitnessScope.policy(hybrid).review(evaluation,
                    registry.require(evaluation.context().protocolId()), result, fatLoss(profile) || profile.getCommercialGoal() != null, Boolean.TRUE.equals(profile.getMaintenance()), true, orchestrator.currentCandidates(evaluation.context()).values(),
                            weekPlan -> orchestrator.validateManual(evaluation.context(),weekPlan)));
            if(stored.getProgressionSnapshot()!=null){
                // A manual change invalidates recommendations tied to the previous dose.
                stored.setProgressionSnapshot(new TrainingPlanResponse.ProgressionSnapshot(
                    "Reavaliar a dose editada antes de progredir.","PROFESSIONAL_REVIEW",List.of(),List.of()));
            }
            stored.setClinicalReview(null);
            stored.setReviewRequiredForEdits(true);
            stored.setValidationStatus("VALIDACAO_TECNICA");
            storage.save(current.getLink(), stored);
            plans.markReviewedRevisionPending(id);
            return stored;
        }
    }

    @Transactional
    public void validateAssociation(PlanoResponseDTO source, TrainingPlanResponse stored, String owner, Authentication actor) {
        authorization.requireSpecialist(actor);
        if (!TrainingExecutionAuthorization.privateDraft(source) || !authorization.isAssignedSpecialist(source, actor)
                || !EstadoPedido.PENDENTE.name().equals(source.getEstadoPedido())
                || stored.getDeterministicPrescription() == null || stored.getUserProfile() == null
                || !stored.getUserProfile().privateRecipient()
                || !Objects.equals(source.getAlunoTempId(), stored.getUserProfile().getAlunoTempId())
                || !plans.eligibleAssociationClient(UUID.fromString(owner))) throw authorization.inaccessiblePlan();
        try (var scope = new FitnessScope(fitness, stored.getUserProfile())) {
            var profile = stored.getUserProfile().toBuilder().studentName(null).studentUsername(owner)
                    .recipientMode(UserProfileRequest.RecipientMode.EXISTING).alunoTempId(null).build();
            var now = Instant.now();
            var context = progression.screeningContext(intake(profile, actor, null, owner), now,
                    creationHistory(owner, null, actor, now));
            var proposed = stored.getDeterministicPrescription().plan();
            if (FitnessScope.active()) {
                var updated = evaluate(profile,context,now,creationHistory(owner,null,actor,now));
                var approved = fitness.select(updated.context(), updated.preview().recovery().state());
                approved.verify(stored.getDeterministicPrescription(),stored.getHybridReview());
                fitness.verifyMedia(approved);
            }
            proposed.sessions().stream().flatMap(s -> s.blocks().stream()).flatMap(b -> b.items().stream())
                    .map(i -> i.dose().exerciseId()).distinct().sorted().forEach(key ->
                        entityManager.refresh(metadata.findById(key).orElseThrow(() -> refused("UNKNOWN_EXERCISE")),
                                LockModeType.PESSIMISTIC_READ));
            var result = orchestrator.validateManual(context, proposed);
            if (result.plan() == null || ((v1() || stored.getHybridReview() != null) && !TrainingQuality.assess(result,
                    orchestrator.currentCandidates(context)).gaps().isEmpty())) throw refused("PRESCRIPTION_UNAVAILABLE");
            if (fatLoss(profile)) {
                var review = evaluate(profile,context,now,creationHistory(owner,null,actor,now));
                requireCardio(profile,review.context(),result,review.preview().recovery().state());
            }
            stored.setUserProfile(profile);
            stored.setClinicalReview(null);
            stored.setReviewRequiredForEdits(true);
            stored.setValidationStatus("VALIDACAO_TECNICA");
        }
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

    private TrainingProgressionService.Evaluation evaluate(UserProfileRequest profile, Context context, Instant now,
            List<com.aneto.registo_horas_service.planos.dto.TrainingHistory.Session> sessions) {
        if (Boolean.TRUE.equals(profile.getMaintenance())) {
            if (FitnessScope.policy(hybrid) == null || context.readiness().goal() != com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal.GENERAL_FITNESS)
                throw refused("GOAL_PROTOCOL_MISMATCH");
            return progression.evaluateAuthorizedHistory(null, context, now, sessions, true);
        }
        var assessment = profile.getPrescriptionIntake().initialAssessment();
        if (assessment!=null && assessment.external()!=null) {
            if (externalPolicy==null || !context.readiness().assessedEntry() || context.recovery()!=Recovery.NORMAL)
                throw refused("EXTERNAL_REVIEW_REQUIRED");
            var external = externalPolicy.assess(assessment, now, !sessions.isEmpty());
            return progression.evaluateAuthorizedHistory(null,context,now,sessions,false,external);
        }
        return progression.evaluateAuthorizedHistory(null, context, now, sessions);
    }

    private static boolean fatLoss(UserProfileRequest profile) {
        return profile.getPrescriptionIntake()!=null && profile.getPrescriptionIntake().goal()==Goal.FAT_LOSS;
    }

    private void requireCardio(UserProfileRequest profile, Context context, Result result, RecoveryPolicy.State state) {
        if (!fatLoss(profile)) return;
        var dose=HybridTrainingPolicy.aerobic(context,result.plan(),orchestrator.currentCandidates(context).values(),state);
        if (dose.issue()!=null) throw refused(dose.issue());
    }

    private Goal resistanceGoal(Goal goal) {
        if (goal != Goal.FAT_LOSS) return goal;
        if (FitnessScope.policy(hybrid) == null || commercial || v1()) throw refused("V1_PROFILE_UNAVAILABLE");
        return Goal.GENERAL_FITNESS;
    }

    private Recovery initialRecovery(UserProfileRequest profile) {
        var baseline=profile.getPrescriptionIntake().initialRecovery();
        return profile.getRoutine()==null ? baseline : profile.getRoutine().recovery(baseline);
    }

    Context intake(UserProfileRequest profile, Authentication actor, PlanoResponseDTO existing) {
        return intake(profile, actor, existing, null);
    }

    private Context intake(UserProfileRequest profile, Authentication actor, PlanoResponseDTO existing, String owner) {
        clinical.requireAutomaticEligibility(profile, true);
        com.aneto.registo_horas_service.planos.modelos.WeeklyRules.validate(profile);
        var input = profile.getPrescriptionIntake();
        if (input == null || input.goal() == null || input.availability() == null || input.equipment() == null
                || input.professionallyObservedPreparation() == null || (profile.getAlunoTempId() != null && !profile.privateRecipient())
                || input.availability().size() < profile.getFrequencyPerWeek()) {
            throw refused("INCOMPLETE_PRESCRIPTION_INTAKE");
        }
        if (profile.privateRecipient()) {
            authorization.requireSpecialist(actor);
            if (profile.getStudentUsername() != null || profile.getAlunoTempId() == null
                    || !profile.getAlunoTempId().startsWith("private:")
                    || (owner != null && !owner.equals(authorization.requireIdentity(actor)))
                    || (existing != null && (!TrainingExecutionAuthorization.privateDraft(existing)
                        || !existing.getAlunoTempId().equals(profile.getAlunoTempId())
                        || !authorization.isAssignedSpecialist(existing, actor)))) throw authorization.inaccessiblePlan();
        } else if (TrainingExecutionAuthorization.privateDraft(existing)) throw authorization.inaccessiblePlan();
        var assessment = input.initialAssessment();
        if (assessment != null) {
            authorization.requireSpecialist(actor);
            if (assessment.external()!=null) {
                if (externalPolicy==null) throw refused("EXTERNAL_DISABLED");
                ExternalObservationPolicy.validateScope(profile, owner==null && existing!=null ? existing.getNomeAluno() : owner, assessment.external());
                externalPolicy.assess(assessment, Instant.now(), false);
            }
            String professional = authorization.requireIdentity(actor);
            // owner is supplied by the authorised reservation/generation path only.
            // Edits use the persisted intake, never an updated questionnaire.
            boolean fresh = assessment.external()!=null && ExternalObservationPolicy.reserved(owner, professional,
                    existing==null ? null : existing.getId().toString());
            if (!profile.privateRecipient() && owner != null && (owner.equals(professional) ||
                    (!fresh && ((existing != null && !processing(existing)) || !plans.initialAssessmentAvailable(owner, professional)))))
                throw refused("INITIAL_ASSESSMENT_NOT_APPLICABLE");
            if (owner == null && (existing == null || !authorization.isAssignedSpecialist(existing, actor)))
                throw authorization.inaccessiblePlan();
            if (!assessment.validOn(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Lisbon")))
                    || input.professionallyObservedPreparation().isEmpty())
                throw refused("INITIAL_ASSESSMENT_INCOMPLETE");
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
        int strengthDays=profile.getFrequencyPerWeek();
        if (fatLoss(profile)) {
            if (FitnessScope.policy(hybrid)==null || commercial || v1()) throw refused("V1_PROFILE_UNAVAILABLE");
            strengthDays = HybridTrainingPolicy.resistanceDaysForFatLoss(strengthDays);
            if (strengthDays == 0) throw refused("CARDIO_NO_SLOT");
            if (Boolean.TRUE.equals(profile.getMaintenance())) throw refused("GOAL_PROTOCOL_MISMATCH");
            profile.setObjective("Redução de massa gorda");
        }
        // Reserve time before planning and warm-up allocation. Never shrink an archived intake.
        boolean mainOnly = Boolean.TRUE.equals(profile.getMainBlockDuration());
        var budget = v1() && owner!=null && !mainOnly ? availability.stream()
                .map(a->new Availability(a.day(),a.minutes()*(100-marginPercent)/100)).toList()
                : List.copyOf(availability);
        var context = new Context(profile.getProtocol(),
                new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED, resistanceGoal(input.goal()),
                        Set.copyOf(input.professionallyObservedPreparation()), Capacity.INDEPENDENT, List.of(), assessment != null),
                level, initialRecovery(profile), Set.copyOf(input.equipment()), Set.of(), budget,
                v1() ? Set.copyOf(TrainingQuality.coveragePatterns()) : Set.of(),
                preferred == null ? Set.of() : Set.copyOf(preferred), Map.of(), Set.copyOf(power.keySet()), strengthDays, Set.of(),
                profile.getWeeklyPreferences() == null ? null : profile.getWeeklyPreferences().days().stream().map(List::copyOf).toList(), mainOnly);
        if (v1() && (!TrainingQuality.v1Profile(context) || profile.getCommercialGoal() != null
                || "Casa".equalsIgnoreCase(profile.getTrainingLocation()))) throw refused("V1_PROFILE_UNAVAILABLE");
        return context;
    }

    private List<TrainingDay> toClassic(Result result, List<Long> ids, Context context) {
        var eligibleEquipment = orchestrator.currentCandidates(context);
        var catalogue = exercises.findAllById(ids).stream().collect(Collectors.toMap(Exercises::getId, row -> row));
        return result.plan().sessions().stream().map(session -> {
            List<TrainingExercise> items = new ArrayList<>();
            var families=new java.util.HashSet<Character>();
            var muscles=new java.util.LinkedHashSet<String>();
            for (var block : session.blocks()) {
                for (int i = 0; i < block.items().size(); i++) {
                    var item = block.items().get(i);
                    var dose = item.dose();
                    var exercise = catalogue.get(dose.exerciseId());
                    if (exercise == null) throw refused("EXERCISE_REMOVED");
                    var candidate=eligibleEquipment.get(dose.exerciseId());
                    if(candidate==null || candidate.revision()!=dose.catalogRevision())throw refused("CATALOG_REVISION_CHANGED");
                    var metadata=candidate.metadata();
                    if(block.purpose()==Purpose.WORK)families.add(WeekComposition.family(metadata));
                    metadata.primaryMuscles().stream().map(Enum::name).sorted().forEach(muscles::add);
                    String tempo = switch (dose.tempo()) {
                        case CONTROLLED_421 -> "4-2-1";
                        case CONTROLLED_202 -> "2-0-2";
                        case CONTROLLED_FAST, EXPLOSIVE_INTENT -> "1-0-2";
                    };
                    int rest = i + 1 == block.items().size()
                            ? block.restAfterRoundSeconds() : block.restBetweenExercisesSeconds();
                    items.add(TrainingExercise.builder().order(items.size() + 1).exerciseId(exercise.getId())
                            .name(exercise.getName()).videoUrl(exercise.getVideoUrl())
                            .equipment(eligibleEquipment.containsKey(dose.exerciseId())
                                ? eligibleEquipment.get(dose.exerciseId()).metadata().equipmentForDisplay(dose.exerciseId()) : null)
                            .sets(Integer.toString(dose.sets())).reps(Integer.toString(dose.reps()))
                            .tempo(item.holdSeconds() > 0 ? item.holdSeconds() + "s" : tempo)
                            .rpe(block.purpose() == Purpose.WORK && item.holdSeconds() == 0 && dose.percent1rm() != null
                                    && dose.percent1rm() < 85 && dose.tempo() != ProtocolRegistry.Tempo.EXPLOSIVE_INTENT
                                    ? (context.recovery() == Recovery.REDUCED || (TrainingQuality.v1Profile(context) && (TrainingQuality.extraReserve(context,candidate)
                                        || (dose.sets()==registry.require(context.protocolId()).sequence().getFirst().sets().min()
                                            && !Boolean.TRUE.equals(context.latestTolerated().get(dose.exerciseId()))))) || context.experience() == com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level.LOW
                                        ? "até 7/10 (≥3 RIR estimadas)" : "até 8/10 (≥2 RIR estimadas)") : null)
                            .rest(rest + "s").intensity(block.purpose() == Purpose.CORE ? "Controlo técnico por lado" :
                                    dose.percent1rm() == null ? null : dose.percent1rm() + "% 1RM")
                            .build());
                }
            }
            String day = Character.toString('A' + result.plan().sessions().indexOf(session));
            return TrainingDay.builder().day(day).focus(WeekComposition.label(families))
                    .primaryMuscles(List.copyOf(muscles)).exercises(items).build();
        }).toList();
    }

    private static UserProfileRequest creationProfile(UserProfileRequest request) {
        if (request.privateRecipient()) return UserProfileRequest.builder().objective(request.getObjective())
                .studentName(request.getStudentName()).alunoTempId(request.getAlunoTempId()).build();
        return UserProfileRequest.builder().objective(request.getObjective()).requestedSpecialistId(request.getRequestedSpecialistId()).build();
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

    static String weeklyTime(int seconds){
        return String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);
    }

    void summarizeDuration(TrainingPlanResponse response, Context ctx,Result result,boolean suggest){
        if(!ctx.mainBlockDuration())return;
        var guides=response.getSessionGuides();
        if(guides==null || guides.size()!=response.getPlan().size())throw refused("SESSION_GUIDE_INCOMPLETE");
        var available=PrescriptionValidator.availability(ctx);
        int shortDays=0,requested=0,work=0,total=0;
        for(int i=0;i<response.getPlan().size();i++){
            var guide=guides.get(response.getPlan().get(i).getDay());
            if(guide==null)throw refused("SESSION_GUIDE_INCOMPLETE");
            int target=available.get(result.plan().sessions().get(i).day())*60;
            int main=guide.phases().stream().filter(phase->"WORK".equals(phase.key())).mapToInt(phase->phase.seconds()).sum();
            if(main<=0 || main>target)throw refused("SESSION_GUIDE_INCOMPLETE");
            requested+=target;
            work+=main;
            total+=guide.totalSeconds();
            if(main<target)shortDays++;
        }
        String text=" · Semana (h:mm:ss) · Principal "+weeklyTime(work)+" de "+weeklyTime(requested)
                +" · Total das seis fases "+weeklyTime(total)+".";
        if(shortDays>0){
            text+=" Faltam "+weeklyTime(requested-work)+" no bloco principal. Sessões abaixo da meta: "+shortDays+".";
            if(!FitnessScope.active() && FitnessScope.policy(hybrid)==null){
                var ceiling=orchestrator.weeklyCeiling(ctx);
                if(ceiling.isPresent() && requested>ceiling.getAsInt())
                    text+=" Meta semanal inviável com o catálogo elegível e os limites de volume. Limite superior teórico: "
                            +weeklyTime(ceiling.getAsInt())+".";
            }
            text+=" Rever a dose e o equipamento com o especialista antes de aprovar.";
            if(suggest)text+=orchestrator.complementReview(ctx,result.plan());
        }
        response.setSummary(response.getSummary()+text);
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, reason);
    }
}
