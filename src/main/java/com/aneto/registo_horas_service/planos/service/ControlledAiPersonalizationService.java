package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.service.ExerciseEligibilityFilter.Candidate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ControlledAiPersonalizationService {
    private static final int MAX_SLOTS = 12;
    private static final int MAX_REPLACEMENTS = 3;

    private record Position(int session, int block, int item) {}
    private record Placement(Position position, Slot slot) {}
    private record Proposal(Plan plan, List<Replacement> replacements) {}

    private final PrescriptionOrchestrator prescriptions;
    private final ExerciseRanker ranker;
    private final AiPersonalizationGateway gateway;

    public Outcome generate(Context context, Style style, boolean explain) {
        return personalize(context, prescriptions.generate(context), style, explain, true);
    }

    public Outcome personalize(Context context, Result baseline, Style style, boolean explain, boolean allowChanges) {
        if (baseline.plan() == null) {
            return outcome(State.NO_VALID_BASELINE, Reason.NO_VALID_BASELINE, baseline, List.of(), List.of(), Metrics.none());
        }
        if (!gateway.availableByPolicy()) {
            return outcome(State.DISABLED, Reason.PROVIDER_DISABLED, baseline, List.of(), List.of(), Metrics.none());
        }
        var original = baseline.plan();
        var catalogue = prescriptions.currentCandidates(context);
        if (!hasCurrentRevisions(original, catalogue)) {
            return fallback(context, baseline, Reason.BASELINE_CHANGED, Metrics.none(), allowChanges);
        }

        var placements = allowChanges ? placements(original, catalogue, context) : List.<Placement>of();
        if (placements.isEmpty() && !explain) {
            return outcome(State.NO_USEFUL_WORK, Reason.NOTHING_REQUESTED, baseline, List.of(), List.of(), Metrics.none());
        }

        var offered = new Offer(AiPersonalizationGateway.VERSION, context.readiness().goal(), style, original.sessions().size(),
                explain, placements.stream().map(Placement::slot).toList());
        var reply = gateway.propose(offered);
        if (reply.advice() == null) {
            return fallback(context, baseline, reply.reason() == null ? Reason.CONTRACT_VIOLATION : reply.reason(), reply.metrics(), allowChanges);
        }
        if (!validAdvice(reply.advice(), offered)) {
            return fallback(context, baseline, Reason.CONTRACT_VIOLATION, reply.metrics(), allowChanges);
        }
        var proposed = replace(original, placements, reply.advice(), catalogue);
        if (proposed == null) return fallback(context, baseline, Reason.NOT_AUTHORIZED, reply.metrics(), allowChanges);

        // Both candidate and original are checked in fresh read transactions after the provider returns.
        var validated = prescriptions.validateManual(context, proposed.plan());
        if (validated.plan() == null) {
            log.info("prescription_ai_rejected replacements={} rules={}", proposed.replacements(), validated.issues());
            return fallback(context, baseline, Reason.VALIDATION_REJECTED, reply.metrics(), allowChanges);
        }
        var explanation = reply.advice().messages().stream().sorted(Comparator.comparingInt(SessionMessage::session))
                .map(message -> new Explanation(message.session(), text(message.message(), style, context, allowChanges))).toList();
        var selected = proposed.replacements().isEmpty() ? baseline : attachSelections(validated, context, catalogue);
        return outcome(State.ACCEPTED, null, selected, proposed.replacements(), explanation, reply.metrics());
    }

    private List<Placement> placements(Plan original, Map<Long, Candidate> catalogue, Context context) {
        var output = new ArrayList<Placement>();
        for (int day = 0; day < original.sessions().size(); day++) {
            var session = original.sessions().get(day);
            var used = new HashSet<Long>();
            session.blocks().forEach(block -> block.items().forEach(item -> used.add(item.dose().exerciseId())));
            for (int block = 0; block < session.blocks().size(); block++) {
                var currentBlock = session.blocks().get(block);
                if (currentBlock.purpose() != Purpose.WORK) continue;
                for (int item = 0; item < currentBlock.items().size(); item++) {
                    if (output.size() == MAX_SLOTS) return List.copyOf(output);
                    var current = currentBlock.items().get(item).dose();
                    if (current.role() == ProtocolRegistry.Role.POWER) continue;
                    var exercise = catalogue.get(current.exerciseId());
                    var alternatives = ranker.alternatives(exercise, catalogue.values(), context, used);
                    if (alternatives.isEmpty()) continue;
                    var choices = new ArrayList<Choice>();
                    choices.add(choice(exercise, context));
                    alternatives.forEach(candidate -> choices.add(choice(candidate, context)));
                    output.add(new Placement(new Position(day, block, item),
                            new Slot(output.size(), current.role(), exercise.id(), List.copyOf(choices))));
                }
            }
        }
        return List.copyOf(output);
    }

    private static Choice choice(Candidate candidate, Context context) {
        return new Choice(candidate.id(), candidate.metadata().patterns().stream().sorted().toList(),
                context.preferredIds().contains(candidate.id()));
    }

    private static boolean validAdvice(Advice advice, Offer offer) {
        if (!AiPersonalizationGateway.VERSION.equals(advice.version()) || advice.rankings() == null || advice.messages() == null
                || advice.rankings().size() != offer.slots().size()
                || advice.messages().size() != (offer.explain() ? offer.sessions() : 0)) return false;
        var seenSlots = new HashSet<Integer>();
        for (var entry : advice.rankings()) {
            if (entry == null || entry.slot() < 0 || entry.slot() >= offer.slots().size()
                    || !seenSlots.add(entry.slot()) || entry.orderedIds() == null) return false;
            var choices = offer.slots().get(entry.slot()).choices().stream().map(Choice::exerciseId).toList();
            if (entry.orderedIds().size() != choices.size()
                    || !new HashSet<>(entry.orderedIds()).equals(new HashSet<>(choices))) return false;
        }
        var seenSessions = new HashSet<Integer>();
        return advice.messages().stream().allMatch(entry -> entry != null && entry.session() >= 0
                && entry.session() < offer.sessions() && entry.message() != null && seenSessions.add(entry.session()));
    }

    private static Proposal replace(Plan original, List<Placement> placements, Advice advice, Map<Long, Candidate> catalogue) {
        var selected = new HashMap<Position, Candidate>();
        var decisions = new ArrayList<Replacement>();
        for (var ranking : advice.rankings().stream().sorted(Comparator.comparingInt(Ranking::slot)).toList()) {
            var placement = placements.get(ranking.slot());
            var current = catalogue.get(placement.slot().currentId());
            var proposed = catalogue.get(ranking.orderedIds().getFirst());
            if (proposed == null || current == null) return null;
            if (current.id() != proposed.id()) {
                if (decisions.size() == MAX_REPLACEMENTS) return null;
                selected.put(placement.position(), proposed);
                decisions.add(new Replacement(ranking.slot(), revision(current), revision(proposed)));
            }
        }

        var sessions = new ArrayList<Session>();
        for (int day = 0; day < original.sessions().size(); day++) {
            var session = original.sessions().get(day);
            var blocks = new ArrayList<Block>();
            for (int block = 0; block < session.blocks().size(); block++) {
                var current = session.blocks().get(block);
                var items = new ArrayList<Item>();
                for (int item = 0; item < current.items().size(); item++) {
                    var existing = current.items().get(item);
                    var alternate = selected.get(new Position(day, block, item));
                    var dose = existing.dose();
                    items.add(alternate == null ? existing : new Item(new OptPhasePolicy.ExerciseDose(alternate.id(),
                            alternate.revision(), dose.role(), dose.sets(), dose.reps(), dose.tempo(), dose.percent1rm(),
                            dose.lowLoadHighVelocityObserved()), existing.holdSeconds()));
                }
                blocks.add(new Block(current.purpose(), List.copyOf(items), current.restBetweenExercisesSeconds(),
                        current.restAfterRoundSeconds()));
            }
            sessions.add(new Session(session.day(), List.copyOf(blocks)));
        }
        return new Proposal(new Plan(original.protocolVersion(), original.policyVersion(), List.copyOf(sessions)), List.copyOf(decisions));
    }

    private Result attachSelections(Result result, Context context, Map<Long, Candidate> catalogue) {
        var selections = result.plan().sessions().stream().flatMap(session -> session.blocks().stream()
                .flatMap(block -> block.items().stream()).map(item -> {
                    var candidate = catalogue.get(item.dose().exerciseId());
                    var score = ranker.rank(candidate, context, Set.of(), Map.of());
                    return new Selection(session.day(), candidate.id(), candidate.revision(), candidate.name(),
                            score.score(), score.factors());
                })).toList();
        return new Result(result.status(), result.plan(), result.sessionSeconds(), result.sessionDuration(),
                result.muscleVolume(), selections, result.issues());
    }

    private Outcome fallback(Context context, Result baseline, Reason reason, Metrics metrics, boolean allowChanges) {
        var checked = prescriptions.validateManual(context, baseline.plan());
        if (checked.plan() == null) {
            return outcome(State.BASELINE_CHANGED, Reason.BASELINE_CHANGED, allowChanges ? prescriptions.generate(context) : checked,
                    List.of(), List.of(), metrics);
        }
        return outcome(State.FALLBACK, reason, baseline, List.of(), List.of(), metrics);
    }

    private static boolean hasCurrentRevisions(Plan plan, Map<Long, Candidate> catalogue) {
        return plan.sessions().stream().flatMap(session -> session.blocks().stream()).flatMap(block -> block.items().stream())
                .map(Item::dose).allMatch(dose -> {
                    var candidate = catalogue.get(dose.exerciseId());
                    return candidate != null && candidate.revision() == dose.catalogRevision();
                });
    }

    private static Revision revision(Candidate candidate) {
        return new Revision(candidate.id(), candidate.revision());
    }

    private static String text(Message message, Style style, Context context, boolean changesAllowed) {
        String explanation = switch (message) {
            case CONSISTENCY -> "Segue a sessão prevista e regista como correu.";
            case CONTROL -> "Mantém a técnica e respeita os intervalos previstos.";
            case SESSION_PURPOSE -> "Esta sessão segue o objectivo definido no motor. " + switch (context.readiness().goal()) {
                case MOBILITY -> "O foco é a mobilidade.";
                case BALANCE -> "O foco é o equilíbrio.";
                case ENDURANCE -> "O foco é a resistência muscular.";
                case STRENGTH -> "O foco é a força.";
                case HYPERTROPHY -> "O foco é o desenvolvimento muscular.";
                case POWER -> "O foco é a potência.";
                case FAT_LOSS -> "O objetivo é a redução de massa gorda, sem garantia de resultado.";
                case GENERAL_FITNESS -> "O foco é a condição física geral.";
            };
        };
        if (!changesAllowed) explanation += context.recovery() == Recovery.REDUCED
                ? " O motor aplicou um limite de recuperação mais conservador."
                : " As decisões de progressão e recuperação do motor foram preservadas.";
        return style == Style.ENCOURAGING ? "Cada sessão conta. " + explanation : explanation;
    }

    private Outcome outcome(State state, Reason reason, Result result, List<Replacement> accepted,
                            List<Explanation> explanations, Metrics metrics) {
        var plan = result.plan();
        var revisions = plan == null ? List.of() : plan.sessions().stream().flatMap(day -> day.blocks().stream())
                .flatMap(block -> block.items().stream()).map(Item::dose)
                .map(dose -> new Revision(dose.exerciseId(), dose.catalogRevision())).distinct().toList();
        log.info("prescription_ai state={} reason={} engine={} prompt={} opt={} revisions={} accepted={} attempts={} ms={} model={} in={} out={} usd={} fallback={}",
                state, reason, plan == null ? null : plan.policyVersion(), AiPersonalizationGateway.VERSION,
                plan == null ? null : plan.protocolVersion(), revisions, accepted, metrics.attempts(), metrics.latencyMs(),
                metrics.model(), metrics.promptTokens(), metrics.outputTokens(), metrics.estimatedCostUsd(),
                state == State.FALLBACK || state == State.BASELINE_CHANGED);
        return new Outcome(state, reason, result, accepted, explanations, metrics);
    }
}
