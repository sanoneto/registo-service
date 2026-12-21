package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Equipment;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogChange;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.Relation;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExerciseMetadataService {
    public enum ProposalSource { MANUAL, AI }
    public record Summary(Long id, String name, String category, String subcategory, State state, List<String> flags, boolean professional, String catalogEquipment, boolean muscleBuilding, ReviewRules.Suggestion suggestion) {
        public Summary(Long id, String name, String category, String subcategory, State state, List<String> flags) {
            this(id,name,category,subcategory,state,flags,false,null,false,null);
        }
    }
    public record Entry(Long id, String name, String category, String subcategory, String videoReference,
                        State state, long revision, ExerciseMetadata metadata, Set<Relation> relations) {}
    public record Eligibility(boolean equipmentAvailable, Set<ExerciseMetadata.Restriction> matchedRestrictions) {}

    private final ExerciseRepository exercises;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseCatalogChangeRepository changes;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public List<Summary> list(State state, String search, boolean flaggedOnly) {
        List<Exercises> inventory = exercises.findAll(Sort.by("name", "id"));
        var byId = metadata.findAll().stream()
                .collect(Collectors.toMap(ExerciseCatalogMetadata::getExerciseId, Function.identity()));
        var professional = exercises.professionalRows().stream()
                .collect(Collectors.toMap(row -> row.getId(), row -> row.getEquipment()));
        var names = frequencies(inventory, exercise -> normalized(exercise.getName()));
        var videos = frequencies(inventory, exercise -> Objects.toString(exercise.getVideoUrl(), "").strip());
        String query = normalized(search);
        return inventory.stream()
                .map(exercise -> {
                    var classification = byId.get(exercise.getId());
                    return new Summary(exercise.getId(), exercise.getName(), exercise.getCategory(),
                            exercise.getSubcategory(), stateOf(classification), flags(exercise, classification, names, videos), professional.containsKey(exercise.getId()),
                            professional.get(exercise.getId()), classification != null && classification.getMetadata() != null
                            && classification.getMetadata().goals().contains(ExerciseMetadata.Goal.HYPERTROPHY)
                            && classification.getMetadata().optPhases().contains(ExerciseMetadata.OptPhase.MUSCULAR_DEVELOPMENT),
                            stateOf(classification)==State.PENDING_REVIEW
                                    ? ReviewRules.suggest(exercise, professional.get(exercise.getId())) : null);
                })
                .filter(row -> state == null || row.state() == state)
                .filter(row -> !flaggedOnly || !row.flags().isEmpty())
                .filter(row -> Long.toString(row.id()).equals(query) || normalized(row.name()).contains(query)
                        || normalized(row.category()).contains(query) || normalized(row.subcategory()).contains(query))
                .toList();
    }

    @Transactional(readOnly = true)
    public Entry detail(long id) {
        return entry(requireExercise(id), metadata.findById(id).orElseGet(() -> new ExerciseCatalogMetadata(id)));
    }

    @Transactional(readOnly = true)
    public Page<ExerciseCatalogChange> history(long id, Pageable page) {
        requireExercise(id);
        return changes.findByExerciseIdOrderByIdDesc(id, page);
    }

    @Transactional
    public Entry propose(long id, long revision, ExerciseMetadata proposal, Set<Relation> relations,
                         ProposalSource source, String note, String actor) {
        var exercise = requireExercise(id);
        var current = requireRevision(id, revision);
        validateProposal(id, proposal, relations);
        current.setMetadata(proposal);
        current.getRelations().clear();
        current.getRelations().addAll(relations);
        current.setState(State.PROPOSED);
        return persist(exercise, current, actor, source == ProposalSource.AI ? "AI_PROPOSAL" : "MANUAL_PROPOSAL", note, null);
    }

    @Transactional
    public Entry review(long id, long revision, State decision, String justification, String actor) {
        var exercise = requireExercise(id);
        var current = requireRevision(id, revision);
        if (current.getState() != State.PROPOSED || (decision != State.VERIFIED && decision != State.REJECTED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Só pode decidir sobre uma proposta pendente.");
        }
        if (decision == State.VERIFIED) {
            validateProposal(id, current.getMetadata(), current.getRelations());
            if (!complete(current.getMetadata()) || current.getMetadata().references().isEmpty()) {
                throw new IllegalArgumentException("Complete os metadados e indique a fundamentação antes da validação.");
            }
        }
        current.setState(decision);
        return persist(exercise, current, actor, decision.name(), justification.strip(), decision == State.VERIFIED ? revision : null);
    }

    @Transactional(readOnly = true)
    public Eligibility check(long id, Set<Equipment> available, Set<String> conditions) {
        var classification = detail(id);
        if (classification.state() != State.VERIFIED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A classificação ainda não está verificada.");
        }
        return evaluate(classification.metadata(), available, conditions);
    }

    static Eligibility evaluate(ExerciseMetadata data, Set<Equipment> available, Set<String> conditions) {
        boolean equipmentAvailable = available.containsAll(data.equipment())
                || data.alternativeEquipment().stream().anyMatch(available::containsAll);
        var restrictions = data.restrictions().stream().filter(r -> conditions.contains(r.conditionCode()))
                .collect(Collectors.toUnmodifiableSet());
        return new Eligibility(equipmentAvailable, restrictions);
    }

    // One explicit decision on an immutable proposal. Keep revision 1 for the original stability variants.
    @Transactional
    Entry confirmEvidence(long id, ExerciseMetadata data, String note, String actor) {
        var exercise = requireExercise(id);
        var row = requireRevision(id, 0);
        if (exercise.isArchived() || row.getState()!=State.PENDING_REVIEW || row.getMetadata()!=null
                || !row.getRelations().isEmpty() || !complete(data) || data.references().isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ficha incompatível com a proposta.");
        validateProposal(id, data, Set.of());
        row.setMetadata(data);
        row.setState(State.VERIFIED);
        return persist(exercise, row, actor, "VERIFIED", note, null);
    }
    private Entry persist(Exercises exercise, ExerciseCatalogMetadata current, String actor, String action, String detail,
                          Long approvedProposalRevision) {
        current.setChangedAt(java.time.Instant.now());
        var updated = entry(exercise, metadata.saveAndFlush(current));
        var snapshot = json.<com.fasterxml.jackson.databind.node.ObjectNode>valueToTree(updated);
        if (approvedProposalRevision != null) snapshot.put("approvedProposalRevision", approvedProposalRevision);
        changes.save(new ExerciseCatalogChange(exercise.getId(), actor, action, detail, snapshot));
        return updated;
    }

    private ExerciseCatalogMetadata requireRevision(long id, long revision) {
        var current = metadata.findById(id).orElseGet(() -> new ExerciseCatalogMetadata(id));
        if (revision != current.getRevision()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A classificação mudou. Volte a carregar o exercício.");
        }
        return current;
    }

    private Exercises requireExercise(long id) {
        return exercises.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void validateProposal(long id, ExerciseMetadata proposal, Set<Relation> relations) {
        for (var extension : proposal.eligibilityExtensions()) {
            if (extension.phase() == null || extension.level() == null || TrainingQuality.core(id, proposal)
                    || !ExerciseEligibilityFilter.allowed(id, proposal, extension.phase(), extension.level()))
                throw new IllegalArgumentException("Extensão incompatível com a variante ou o nível técnico.");
        }
        if (!Collections.disjoint(proposal.primaryMuscles(), proposal.secondaryMuscles())) {
            throw new IllegalArgumentException("O mesmo músculo não deve constar como principal e secundário.");
        }
        Set<Long> targets = new HashSet<>();
        for (Relation relation : relations) {
            if (relation.targetExerciseId() == id || !targets.add(relation.targetExerciseId())) {
                throw new IllegalArgumentException("Cada relação deve apontar para um exercício diferente e aparecer uma só vez.");
            }
        }
        if (exercises.findAllById(targets).size() != targets.size()) {
            throw new IllegalArgumentException("Uma relação refere um exercício inexistente.");
        }
    }

    private static Entry entry(Exercises exercise, ExerciseCatalogMetadata metadata) {
        return new Entry(exercise.getId(), exercise.getName(), exercise.getCategory(), exercise.getSubcategory(),
                exercise.getVideoUrl(), metadata.getState(), metadata.getRevision(), metadata.getMetadata(),
                Set.copyOf(metadata.getRelations()));
    }

    private static State stateOf(ExerciseCatalogMetadata metadata) {
        return metadata == null ? State.PENDING_REVIEW : metadata.getState();
    }

    private static List<String> flags(Exercises exercise, ExerciseCatalogMetadata classification,
                                      Map<String, Long> names, Map<String, Long> videos) {
        List<String> flags = new ArrayList<>();
        if (names.getOrDefault(normalized(exercise.getName()), 0L) > 1) flags.add("NORMALIZED_NAME_COLLISION");
        String video = Objects.toString(exercise.getVideoUrl(), "").strip();
        if (video.isEmpty()) flags.add("MISSING_VIDEO");
        else if (videos.getOrDefault(video, 0L) > 1) flags.add("SHARED_VIDEO_REFERENCE");
        if (normalized(exercise.getCategory()).isEmpty()) flags.add("MISSING_LEGACY_CATEGORY");
        if (classification == null || !complete(classification.getMetadata())) flags.add("INCOMPLETE_METADATA");
        if (classification != null && classification.getMetadata() != null
                && legacyCategoryConflicts(exercise.getCategory(), classification.getMetadata().patterns())) {
            flags.add("CHECK_LEGACY_CLASSIFICATION");
        }
        return flags;
    }

    static boolean legacyCategoryConflicts(String category, Set<ExerciseMetadata.Pattern> patterns) {
        return !patterns.isEmpty() && switch (normalized(category)) {
            case "cardio" -> !patterns.contains(ExerciseMetadata.Pattern.LOCOMOTION);
            case "mobilidade", "alongamento" -> !patterns.contains(ExerciseMetadata.Pattern.MOBILITY);
            default -> false;
        };
    }

    private static boolean complete(ExerciseMetadata data) {
        return data != null && !data.primaryMuscles().isEmpty() && !data.planes().isEmpty() && !data.patterns().isEmpty()
                && !data.contractions().isEmpty();
    }

    private static Map<String, Long> frequencies(List<Exercises> inventory, Function<Exercises, String> key) {
        return inventory.stream().collect(Collectors.groupingBy(key, Collectors.counting()));
    }

    private static String normalized(String text) {
        return Normalizer.normalize(Objects.toString(text, "").strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("[^\\p{Alnum}]+", " ").strip();
    }
}

