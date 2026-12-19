package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft;
import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft.SuggestedRelation;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import static com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExerciseClassificationQualityTest {
    @Test
    void flagsMissingEvidenceAndContradictoryFieldsWithoutApprovingTheDraft() {
        var data = new ExerciseMetadata(Set.of(Muscle.QUADRICEPS), Set.of(Muscle.QUADRICEPS), Set.of(Pattern.SQUAT),
                Set.of(Plane.SAGITTAL), Set.of(), Set.of(), null, Level.MODERATE, Level.MODERATE, Level.LOW,
                Laterality.BILATERAL, Set.of(Contraction.ISOMETRIC), Articulation.SINGLE_JOINT,
                Set.of(OptPhase.POWER), Set.of(Goal.POWER), Set.of(), Set.of(), Set.of(
                    new Restriction("FIXTURE_LIMIT", RestrictionAction.EXCLUDE, "Fixture"),
                    new Restriction("FIXTURE_LIMIT", RestrictionAction.REQUIRE_PROFESSIONAL_REVIEW, "Fixture")), Set.of());
        var draft = draft(1, data, Set.of());
        var codes = codes(draft, Map.of(1L, draft));
        assertTrue(codes.containsAll(Set.of("MUSCLE_ROLE_OVERLAP", "ARTICULATION_PATTERN_CONFLICT", "REVIEW_FIELD_INCOMPLETE",
                "POWER_ISOMETRIC_ONLY", "CONFLICTING_CONDITIONAL_ACTION", "CONDITIONAL_RESTRICTION_NEEDS_DIRECT_EVIDENCE",
                "OPT_CONTEXT_REQUIRED", "GENERAL_SOURCE_SCOPE_ONLY")));
    }

    @Test
    void detectsInvertedProgressionCyclesAndBiomechanicallyInconsistentEquivalence() {
        var easier = draft(2, movement(Pattern.SQUAT, Plane.SAGITTAL, Level.LOW),
                Set.of(new SuggestedRelation(1L, PROGRESSION, "Fixture")));
        var harder = draft(1, movement(Pattern.SQUAT, Plane.SAGITTAL, Level.HIGH),
                Set.of(new SuggestedRelation(2L, PROGRESSION, "Fixture"),
                    new SuggestedRelation(3L, EQUIVALENT, "Fixture"),
                    new SuggestedRelation(4L, REGRESSION, "Fixture")));
        var different = draft(3, movement(Pattern.VERTICAL_PULL, Plane.FRONTAL, Level.HIGH), Set.of());
        var findings = codes(harder, Map.of(1L, harder, 2L, easier, 3L, different));
        assertTrue(findings.containsAll(Set.of("PROGRESSION_CYCLE", "PROGRESSION_DIFFICULTY_INVERTED",
                "EQUIVALENCE_BIOMECHANICAL_CONFLICT", "RELATION_TARGET_UNASSESSED")));
    }

    private List<String> codes(ExerciseClassificationDraft draft, Map<Long, ExerciseClassificationDraft> batch) {
        return ExerciseClassificationQuality.assess(draft, batch, ExerciseClassificationQuality.progressionGraph(batch.values()))
                .stream().map(ExerciseClassificationQuality.Finding::code).toList();
    }

    private ExerciseClassificationDraft draft(long id, ExerciseMetadata metadata, Set<SuggestedRelation> relations) {
        return new ExerciseClassificationDraft(id, "Fixture", "Fixture", Set.of("references"),
                Set.of("NASM_OPT"), metadata, relations);
    }

    private ExerciseMetadata movement(Pattern pattern, Plane plane, Level difficulty) {
        return new ExerciseMetadata(Set.of(Muscle.QUADRICEPS), Set.of(), Set.of(pattern), Set.of(plane), Set.of(), Set.of(),
                difficulty, Level.LOW, Level.LOW, Level.LOW, Laterality.BILATERAL, Set.of(Contraction.CONCENTRIC),
                Articulation.MULTI_JOINT, Set.of(OptPhase.STRENGTH_ENDURANCE), Set.of(Goal.STRENGTH), Set.of(Level.LOW),
                Set.of(Capacity.INDEPENDENT), Set.of(), Set.of());
    }
}
