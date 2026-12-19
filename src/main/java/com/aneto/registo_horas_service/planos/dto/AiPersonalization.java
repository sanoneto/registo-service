package com.aneto.registo_horas_service.planos.dto;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Pattern;
import com.aneto.registo_horas_service.planos.dto.Prescription.Result;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Role;
import com.aneto.registo_horas_service.planos.service.TrainingProgressionService;

import java.math.BigDecimal;
import java.util.List;

public final class AiPersonalization {
    private AiPersonalization() {}

    public enum Style { CONCISE, ENCOURAGING, TECHNIQUE_FOCUSED }
    public enum Message { CONSISTENCY, CONTROL, SESSION_PURPOSE }
    public enum State { DISABLED, NO_VALID_BASELINE, NO_USEFUL_WORK, ACCEPTED, FALLBACK, BASELINE_CHANGED }
    public enum Reason {
        PROVIDER_DISABLED, NO_VALID_BASELINE, NOTHING_REQUESTED, PROVIDER_UNAVAILABLE, TIMEOUT, BUSY, BUDGET,
        INVALID_JSON, CONTRACT_VIOLATION, NOT_AUTHORIZED, VALIDATION_REJECTED, BASELINE_CHANGED
    }

    public record Choice(long exerciseId, List<Pattern> patterns, boolean preferred) {}
    public record Slot(int slot, Role role, long currentId, List<Choice> choices) {}
    public record Offer(String version, Goal goal, Style style, int sessions, boolean explain, List<Slot> slots) {}

    public record Ranking(int slot, List<Long> orderedIds) {}
    public record SessionMessage(int session, Message message) {}
    public record Advice(String version, List<Ranking> rankings, List<SessionMessage> messages) {}

    public record Metrics(String model, int attempts, long latencyMs, Long promptTokens, Long outputTokens,
                          BigDecimal estimatedCostUsd) {
        public static Metrics none() { return new Metrics(null, 0, 0, null, null, null); }
    }

    public record Revision(long exerciseId, long revision) {}
    public record Replacement(int slot, Revision previous, Revision selected) {}
    public record Explanation(int session, String text) {}
    public record Outcome(State state, Reason reason, Result prescription, List<Replacement> accepted,
                          List<Explanation> explanations, Metrics metrics) {}
    public record ProgressionOutcome(TrainingProgressionService.Preview deterministic, Outcome personalization, List<String> backendGuidance) {}
}
