package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Readiness;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PhaseTransitionService {
    public enum Action { ENTER, MAINTAIN, PROGRESS, REGRESS, HOLD, PROFESSIONAL_REVIEW }
    public record Decision(String version, Action action, OptPhase current, OptPhase requested, List<String> reasons) {}

    private final ProtocolRegistry registry;
    private final OptPhasePolicy policy;

    public Decision assess(String current, String requested, Readiness readiness) {
        var target = registry.require(requested);
        var previous = current == null ? null : registry.require(current);
        OptPhase origin = previous == null ? null : previous.phase();
        // An entry assessment cannot authorize progression from an existing phase.
        if (previous != null && readiness.assessedEntry())
            readiness = new Readiness(readiness.screening(), readiness.goal(), readiness.observedPreparation(),
                    readiness.capacity(), readiness.recentSessions());
        var reasons = policy.preparationIssues(target, readiness);
        Action action;
        if (reasons.contains("SCREENING_REQUIRES_REVIEW")) action = Action.PROFESSIONAL_REVIEW;
        else if (!reasons.isEmpty()) action = Action.HOLD;
        else if (origin == null) action = Action.ENTER;
        else if (origin == target.phase()) action = Action.MAINTAIN;
        else if (origin.ordinal() > target.phase().ordinal()) action = Action.REGRESS;
        else action = Action.PROGRESS;
        return new Decision(target.version(), action, origin, target.phase(), reasons);
    }
}
