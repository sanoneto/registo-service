package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.TrainingHistory.*;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.TrainingSessionObservation;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingSessionObservationRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainingHistoryService {
    private static final Pattern REPS = Pattern.compile("^([0-9]{1,3})(?:\\s*[-–]\\s*([0-9]{1,3}))?$");
    private static final Pattern KG = Pattern.compile("(?i)^([0-9]{1,4}(?:[.,][0-9]{1,3})?)\\s*kg$");

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    TechnicalCatalogue technical;
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseCatalogMetadataRepository catalogue;
    private final TrainingSessionObservationRepository observations;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public String planVersion(UUID planId, Authentication actor) {
        authorization.requireIdentity(actor);
        var plan = authorization.loadPlan(planId, false);
        return digest(authorization.requireExecutionSnapshot(plan, actor, observedBySpecialist(plan, actor)));
    }

    @Transactional(readOnly = true)
    public List<Session> history(UUID planId, Authentication actor) {
        authorization.requireIdentity(actor);
        var plan = authorization.loadPlan(planId, false);
        var subject = authorizeSubject(plan, actor);
        return snapshots(observations.findTop100BySubjectAndPlanIdOrderByPerformedAtDescIdDesc(subject, planId));
    }

    @Transactional(readOnly = true)
    public List<Session> recent(UUID planId, Authentication actor, Instant asOf) {
        authorization.requireIdentity(actor);
        var plan = authorization.loadPlan(planId, false);
        var subject = authorizeSubject(plan, actor);
        authorization.requireExecutionSnapshot(plan, actor, observedBySpecialist(plan, actor));
        return recentForSubject(subject, asOf);
    }

    @Transactional(readOnly = true)
    public List<Session> recentForPrescription(PlanoResponseDTO plan, Authentication actor, Instant asOf) {
        String subject = plan == null ? stableSubject(authorization.requireIdentity(actor)) : authorizeSubject(plan, actor);
        return recentForSubject(subject, asOf);
    }

    private List<Session> recentForSubject(String subject, Instant asOf) {
        return snapshots(observations.findTop100BySubjectAndPerformedAtGreaterThanEqualOrderByPerformedAtDescIdDesc(
                subject, asOf.minus(56, ChronoUnit.DAYS))).stream()
                .filter(session -> !session.performedAt().isAfter(asOf)).toList();
    }

    @Transactional
    public Session record(UUID planId, UUID sessionKey, Submission submitted, Authentication actor) {
        String recorder = authorization.requireIdentity(actor);
        var plan = authorization.loadPlan(planId, true);
        String subject = authorizeSubject(plan, actor);
        var content = executable(plan, actor);
        var source = observedBySpecialist(plan, actor) ? Source.PROFESSIONAL_OBSERVED : Source.PRACTITIONER_DECLARED;
        Instant performed = submitted.performedAt().truncatedTo(ChronoUnit.MICROS);
        Instant now = Instant.now();
        if (performed.isAfter(now) || performed.isBefore(Instant.EPOCH)) throw new IllegalArgumentException("Data de treino inválida.");
        if (submitted.sets().stream().map(SetInput::performedAt).filter(Objects::nonNull)
                .anyMatch(time -> time.isBefore(performed) || time.isAfter(now))) {
            throw new IllegalArgumentException("Data de execução de série fora da sessão.");
        }
        var ordered = submitted.sets().stream().sorted(Comparator.comparingLong(SetInput::exerciseId)
                .thenComparingInt(SetInput::set)).toList();
        var request = new Submission(submitted.planVersion(), submitted.day(), performed, ordered, submitted.checkIn());
        String requestDigest = digest(List.of(recorder, source, request));
        var existing = observations.findBySubjectAndPlanIdAndSessionKey(subject, planId, sessionKey);
        if (existing.isPresent()) {
            if (requestDigest.equals(existing.get().getRequestDigest())) return existing.get().snapshot();
            throw conflict("O identificador de sessão já está associado a outro registo.");
        }
        if (!digest(content).equals(request.planVersion())) throw conflict("A versão da prescrição mudou.");
        if (observations.existsBySubjectAndPlanIdAndDayAndPerformedAt(subject, planId, request.day(), performed)) {
            throw conflict("Já existe uma sessão para este dia e instante de execução.");
        }

        var prescribed = prescribedExercises(content, request.day());
        var records = snapshotSets(request.sets(), prescribed, content);
        var completion = completion(records, prescribed);
        var week = performed.atOffset(ZoneOffset.UTC).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var profile = content.getUserProfile();
        String protocol = profile == null ? null : profile.getProtocol();
        var details = new Details(protocol, source, Source.SYSTEM_CALCULATED, completion,
                request.checkIn() == null ? null : Source.PRACTITIONER_DECLARED, request.checkIn(), records);
        var record = new Session(sessionKey, planId, request.planVersion(), request.day(), performed,
                week, now.truncatedTo(ChronoUnit.MICROS), recorder, details);
        return observations.saveAndFlush(new TrainingSessionObservation(subject, requestDigest, record)).snapshot();
    }

    private String authorizeSubject(PlanoResponseDTO plan, Authentication actor) {
        if (!observedBySpecialist(plan, actor)) {
            authorization.requireOwner(plan, actor);
            return stableSubject(authorization.requireIdentity(actor));
        }
        if (!plan.isContaAssociada() || plan.getNomeAluno() == null) throw authorization.inaccessiblePlan();
        return stableSubject(plan.getNomeAluno());
    }

    private String stableSubject(String owner) {
        try {
            return UUID.fromString(owner).toString();
        } catch (IllegalArgumentException ex) {
            throw authorization.inaccessiblePlan();
        }
    }

    private boolean observedBySpecialist(PlanoResponseDTO plan, Authentication actor) {
        return authorization.isAssignedSpecialist(plan, actor) && !authorization.matchesActor(plan.getNomeAluno(), actor);
    }

    private TrainingPlanResponse executable(PlanoResponseDTO plan, Authentication actor) {
        return observedBySpecialist(plan, actor) ? authorization.requireObservedExecution(plan, actor)
                : authorization.requireExecution(plan, actor);
    }

    private Map<Long, TrainingExercise> prescribedExercises(TrainingPlanResponse plan, String day) {
        var trainingDays = new ArrayList<TrainingDay>();
        if (plan.getClinicalPlan() != null) {
            plan.getClinicalPlan().forEach(item -> trainingDays.add(new TrainingDay(item.getDay(), item.getExercises())));
        }
        if (trainingDays.isEmpty() && plan.getPlan() != null) trainingDays.addAll(plan.getPlan());
        var matchingDays = trainingDays.stream().filter(item -> day.equals(item.getDay())).toList();
        if (matchingDays.size() != 1 || matchingDays.getFirst().getExercises() == null) {
            throw new IllegalArgumentException("O dia não está identificado inequivocamente na prescrição.");
        }
        var exercises = matchingDays.getFirst().getExercises();
        var keyed = new LinkedHashMap<Long, TrainingExercise>();
        for (var exercise : exercises) {
            if (exercise.getExerciseId() == null || keyed.putIfAbsent(exercise.getExerciseId(), exercise) != null) {
                throw new IllegalArgumentException("A prescrição não identifica inequivocamente todos os exercícios deste dia.");
            }
        }
        return keyed;
    }

    private List<SetRecord> snapshotSets(List<SetInput> incoming, Map<Long, TrainingExercise> prescribed,
                                          TrainingPlanResponse content) {
        // executable() has verified the audit chain for these persisted doses.
        var prescription = content.getDeterministicPrescription();
        var pinned = new HashMap<Long,Long>();
        if (prescription != null) {
            for (var session : prescription.plan().sessions()) for (var block : session.blocks()) for (var unit : block.items()) {
                var dose = unit.dose();
                var previous = pinned.putIfAbsent(dose.exerciseId(), dose.catalogRevision());
                if (previous != null && previous != dose.catalogRevision()) throw conflict("Revisões contraditórias.");
            }
        }
        var catalogRows = catalogue.findAllById(incoming.stream().map(SetInput::exerciseId).distinct().toList()).stream()
                .collect(Collectors.toMap(item -> item.getExerciseId(), Function.identity()));
        var keys = new HashSet<String>();
        var records = new ArrayList<SetRecord>();
        for (var item : incoming) {
            var exercise = prescribed.get(item.exerciseId());
            var entry = catalogRows.get(item.exerciseId());
            var inferred = prescription==null || technical==null ? null : technical.current(entry,item.exerciseRevision());
            if (exercise == null || entry == null || (inferred==null && (entry.getState() != State.VERIFIED || entry.getMetadata() == null))
                    || (prescription == null ? entry.getRevision() != item.exerciseRevision()
                        : !Objects.equals(pinned.get(item.exerciseId()), item.exerciseRevision()))) {
                throw conflict("Exercício ou revisão não corresponde à prescrição e catálogo actuais.");
            }
            var maxSets = bound(exercise.getSets(), true);
            if (!keys.add(item.exerciseId() + ":" + item.set()) || (maxSets != null && item.set() > maxSets)) {
                throw new IllegalArgumentException("Série repetida ou fora da prescrição.");
            }
            records.add(new SetRecord(item, bound(exercise.getReps(), false), bound(exercise.getReps(), true),
                    kilograms(exercise.getCargaSugerida()), bound(exercise.getSets(), false), (inferred==null ? entry.getMetadata() : inferred.metadata()).primaryMuscles()));
        }
        return List.copyOf(records);
    }

    private Completion completion(List<SetRecord> records, Map<Long, TrainingExercise> prescribed) {
        if (records.stream().anyMatch(row -> !row.observation().completed())) return Completion.INCOMPLETE;
        var numbers = records.stream().collect(Collectors.groupingBy(row -> row.observation().exerciseId(),
                Collectors.mapping(row -> row.observation().set(), Collectors.toSet())));
        boolean unknown = false;
        for (var exercise : prescribed.values()) {
            Integer min = bound(exercise.getSets(), false);
            if (min == null) unknown = true;
            else if (!java.util.stream.IntStream.rangeClosed(1, min).allMatch(
                    number -> numbers.getOrDefault(exercise.getExerciseId(), Set.of()).contains(number))) {
                return Completion.INCOMPLETE;
            }
        }
        return unknown ? Completion.UNKNOWN : Completion.COMPLETE;
    }

    private static Integer bound(String text, boolean upper) {
        if (text == null) return null;
        var matcher = REPS.matcher(text.strip());
        if (!matcher.matches()) return null;
        return Integer.parseInt(upper && matcher.group(2) != null ? matcher.group(2) : matcher.group(1));
    }

    private static BigDecimal kilograms(String text) {
        if (text == null) return null;
        var matcher = KG.matcher(text.strip());
        return matcher.matches() ? new BigDecimal(matcher.group(1).replace(',', '.')) : null;
    }

    private String digest(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(value)));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Não foi possível calcular a versão do registo.", ex);
        }
    }

    private static List<Session> snapshots(List<TrainingSessionObservation> rows) {
        return rows.stream().map(TrainingSessionObservation::snapshot).toList();
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
