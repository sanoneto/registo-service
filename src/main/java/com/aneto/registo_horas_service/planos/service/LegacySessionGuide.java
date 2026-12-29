package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.response.SessionGuide;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public final class LegacySessionGuide {
    private final WorkoutSessionRepository sessions;
    private final boolean enabled;
    private final ObjectMapper json;

    public LegacySessionGuide(WorkoutSessionRepository sessions, ObjectMapper json,
                              @Value("${training.guided.legacy:false}") boolean enabled) {
        this.sessions = sessions;
        this.enabled = enabled;
        this.json = json;
    }

    // Only decorate the outgoing DTO. Storage and professional editing use the original.
    public TrainingPlanResponse view(TrainingPlanResponse plan, String id, String principal) {
        if (plan == null || plan.getSessionGuides() != null || plan.isLegacyReadOnly()
                || Boolean.FALSE.equals(plan.getExecutionEligible())) return plan;
        var guides = derive(plan);
        if (guides.isEmpty()) return plan;
        if (!enabled) {
            // Rollback: expose only ongoing sessions for the authenticated practitioner.
            if (principal == null || !principal.equals(plan.getUserProfile().getStudentUsername())
                    || id == null) return plan;
            UUID uuid;
            try { uuid = UUID.fromString(id); }
            catch (IllegalArgumentException invalid) { return plan; }
            guides.keySet().removeIf(day -> !sessions.findSnapshot(principal, uuid, day)
                    .map(snapshot -> active(snapshot.history())).orElse(false));
        }
        return guides.isEmpty() ? plan : plan.toBuilder().sessionGuides(Map.copyOf(guides)).build();
    }

    private boolean active(String history) {
        try { return history != null && json.readTree(history).path("active").isObject(); }
        catch (com.fasterxml.jackson.core.JsonProcessingException malformed) { return false; }
    }

    static SessionGuide forExecution(TrainingPlanResponse plan, String day) {
        return (plan.getSessionGuides() == null ? derive(plan) : plan.getSessionGuides()).get(day);
    }

    private static Map<String, SessionGuide> derive(TrainingPlanResponse plan) {
        var result = plan.getDeterministicPrescription();
        var days = plan.getPlan();
        if (result == null || result.plan() == null || result.plan().sessions() == null
                || days == null || days.size() != result.plan().sessions().size()
                || result.sessionDuration() == null || result.sessionSeconds() == null
                || plan.getUserProfile() == null || plan.isLegacyReadOnly()) return Map.of();
        String level = switch (plan.getUserProfile().getExerciseHistory()) {
            case "sedentary", "beginner_0_6m", "return_long", "return_short" -> "LOW";
            case "intermediate_6_12m", "intermediate_1_2y" -> "MODERATE";
            case "advanced_2_5y", "elite_5y", "athlete" -> "HIGH";
            case null, default -> null;
        };
        if (level == null) return Map.of();
        var guides = new LinkedHashMap<String,SessionGuide>();
        var seen = new HashSet<java.time.DayOfWeek>();
        for (int i = 0; i < days.size(); i++) {
            var day = days.get(i);
            var session = result.plan().sessions().get(i);
            if (day == null || !Character.toString('A' + i).equals(day.getDay())
                    || session == null || session.day() == null || !seen.add(session.day())) return Map.of();
            var time = result.sessionDuration().get(session.day());
            if (time == null || !Objects.equals(result.sessionSeconds().get(session.day()), time.totalSeconds())) continue;
            var phases = phases(day, session, time);
            if (!phases.isEmpty()) guides.put(day.getDay(), new SessionGuide(1, level,
                    result.plan().protocolVersion(), time.totalSeconds(), phases));
        }
        return guides;
    }

    private static List<SessionGuide.Phase> phases(TrainingDay day, Session session, Duration time) {
        if (day.getExercises() == null || session.blocks() == null || time.workSeconds() <= 0
                || time.restSeconds() < 0 || time.transitionSeconds() < 0 || time.coolDownSeconds() < 0
                || time.complementarySeconds() < 0 || time.totalSeconds() <= 0) return List.of();
        var indices = new EnumMap<Purpose,List<Integer>>(Purpose.class);
        int index = 0;
        int last = -1;
        // Explicit warm-up and mobility blocks require laterality absent from the snapshot.
        var order = List.of(Purpose.WORK, Purpose.CORE);
        for (var block : session.blocks()) {
            if (block == null || block.purpose() == null || block.items() == null || block.items().isEmpty()
                    || block.purpose() == Purpose.WARM_UP || block.purpose() == Purpose.MOBILITY
                    || order.indexOf(block.purpose()) < last) return List.of();
            last = order.indexOf(block.purpose());
            for (var item : block.items()) {
                if (item == null || item.dose() == null || index >= day.getExercises().size()) return List.of();
                var ex = day.getExercises().get(index);
                var dose = item.dose();
                if (ex == null || !Objects.equals(ex.getExerciseId(), dose.exerciseId())
                        || !Integer.toString(dose.sets()).equals(ex.getSets())
                        || !Integer.toString(dose.reps()).equals(ex.getReps())) return List.of();
                indices.computeIfAbsent(block.purpose(), k -> new ArrayList<>()).add(index++);
            }
        }
        if (index != day.getExercises().size() || !indices.containsKey(Purpose.WORK)
                || indices.containsKey(Purpose.CORE) != (time.complementarySeconds() > 0)) return List.of();

        var prep = session.preparation();
        if (prep == null && !time.approachExercises().isEmpty()) return List.of();
        int general = prep == null ? time.warmUpSeconds() : prep.general() * 60;
        int mobility = prep == null ? 0 : prep.mobility() * 60;
        int specific = time.warmUpSeconds() - general - mobility;
        int work = time.workSeconds() + time.restSeconds() + time.transitionSeconds() - time.complementarySeconds();
        if (general < 0 || mobility < 0 || specific < 0 || work <= 0
                || (prep != null && time.approachExercises().isEmpty() && specific != prep.activation() * 60)
                || (prep != null && (specific < prep.activation() * 60 || time.coolDownSeconds() != prep.finish() * 60)))
            return List.of();
        var phases = new ArrayList<SessionGuide.Phase>();
        add(phases, "WARM_UP", general, "Siga o aquecimento aprovado e os limites indicados pelo especialista.", List.of());
        add(phases, "MOBILITY", mobility, "Respeite os movimentos e a amplitude indicados no plano.", List.of());
        add(phases, "PREP", specific, "Siga apenas a preparação prescrita. Não acrescente séries de trabalho.", List.of());
        add(phases, "WORK", work, "Consulte o vídeo e as instruções de cada exercício. Mantenha a dose prescrita.", indices.get(Purpose.WORK));
        add(phases, "CORE", time.complementarySeconds(), "Mantenha a ordem e as pausas indicadas.", indices.get(Purpose.CORE));
        add(phases, "COOL_DOWN", time.coolDownSeconds(), "Siga as indicações de retorno à calma do plano.", List.of());
        return List.copyOf(phases);
    }

    private static void add(List<SessionGuide.Phase> phases, String key, int seconds, String cue, List<Integer> indices) {
        if (seconds > 0) phases.add(new SessionGuide.Phase(key, seconds, cue, List.copyOf(indices)));
    }
}
