package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
class DiaryPlans {
    enum Goal { FAT_LOSS, HYPERTROPHY, STRENGTH, ENDURANCE, MAINTENANCE, GENERAL_FITNESS, UNKNOWN }
    enum Slot { TRAINING, REST, EMPTY, UNKNOWN }
    record Context(UUID id, Goal goal, LocalDate start, LocalDate end, List<Slot> week) {}

    private final DiaryMeals meals;
    private final TrainingExecutionAuthorization authorization;

    DiaryPlans(DiaryMeals meals, TrainingExecutionAuthorization authorization) {
        this.meals = meals;
        this.authorization = authorization;
    }

    @Transactional(readOnly = true)
    public List<Context> available(UUID owner, Authentication actor, UUID selected) {
        if (!owner.toString().equals(actor.getName())) throw new AccessDeniedException("Conta inválida");
        List<Context> result = new ArrayList<>();
        for (UUID id : meals.activePlans(owner)) {
            if (selected != null && !selected.equals(id)) continue;
            try {
                var plan = authorization.requirePlanRead(id.toString(), actor);
                if (!owner.equals(plan.getClienteId())) continue;
                var snapshot = authorization.requireExecutionSnapshot(plan, actor, false);
                result.add(new Context(id, goal(snapshot), date(plan.getDataInicio()), date(plan.getDataFim()), week(snapshot)));
            } catch (AccessDeniedException denied) {
                // Inaccessible plans are indistinguishable from absent plans.
            }
        }
        return result;
    }

    private static LocalDate date(String value) {
        return value == null ? null : LocalDate.parse(value);
    }

    static Goal goal(TrainingPlanResponse snapshot) {
        var profile = snapshot.getUserProfile();
        if (profile == null) return Goal.UNKNOWN;
        if (Boolean.TRUE.equals(profile.getMaintenance())) return Goal.MAINTENANCE;
        if (profile.getCommercialGoal() != null) return Goal.FAT_LOSS;
        var intake = profile.getPrescriptionIntake();
        if (intake == null || intake.goal() == null) return Goal.UNKNOWN;
        return switch (intake.goal()) {
            case FAT_LOSS -> Goal.FAT_LOSS;
            case HYPERTROPHY -> Goal.HYPERTROPHY;
            case STRENGTH -> Goal.STRENGTH;
            case ENDURANCE -> Goal.ENDURANCE;
            case GENERAL_FITNESS -> Goal.GENERAL_FITNESS;
            default -> Goal.UNKNOWN;
        };
    }

    static List<Slot> week(TrainingPlanResponse snapshot) {
        var prescription = snapshot.getDeterministicPrescription();
        var days = new ArrayList<>(Collections.nCopies(7, Slot.EMPTY));
        if (prescription != null && prescription.plan() != null && prescription.plan().sessions() != null
                && !prescription.plan().sessions().isEmpty()) {
            for (var session : prescription.plan().sessions()) {
                if (session == null || session.day() == null) return Collections.nCopies(7, Slot.UNKNOWN);
                days.set(session.day().ordinal(), Slot.TRAINING);
            }
            return days;
        }
        // Legacy numbered sessions have no reliable calendar mapping.
        var labels = List.of("segunda-feira","terça-feira","quarta-feira","quinta-feira","sexta-feira","sábado","domingo");
        if (snapshot.getPlan() == null || snapshot.getPlan().isEmpty()) return Collections.nCopies(7, Slot.UNKNOWN);
        for (var session : snapshot.getPlan()) {
            if (session == null || session.getDay() == null) return Collections.nCopies(7, Slot.UNKNOWN);
            String label = session.getDay().strip().toLowerCase(Locale.ROOT);
            boolean rest = label.endsWith(" - descanso");
            int index = labels.indexOf(label.replaceFirst(" - descanso$", ""));
            boolean exercises = session.getExercises() != null && !session.getExercises().isEmpty();
            if (index < 0 || rest == exercises || days.get(index) != Slot.EMPTY) return Collections.nCopies(7, Slot.UNKNOWN);
            days.set(index, rest ? Slot.REST : Slot.TRAINING);
        }
        return days;
    }
}
