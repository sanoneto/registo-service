package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind;

import java.util.*;

final class ExerciseClassificationQuality {
    enum Severity { MISSING, CONTRADICTION, REVIEW }
    record Finding(String code, Severity severity, String field, Long targetExerciseId, String detail) {}

    static final List<String> OPT_CONTEXT = List.of(
            "variante", "carga relativa", "velocidade ou intenção", "estabilidade e apoios",
            "volume e dose", "capacidade funcional e qualidade do movimento");
    private static final Set<ExerciseMetadata.Pattern> COMPOUND = EnumSet.of(
            ExerciseMetadata.Pattern.SQUAT, ExerciseMetadata.Pattern.HINGE, ExerciseMetadata.Pattern.LUNGE,
            ExerciseMetadata.Pattern.HORIZONTAL_PUSH, ExerciseMetadata.Pattern.HORIZONTAL_PULL,
            ExerciseMetadata.Pattern.VERTICAL_PUSH, ExerciseMetadata.Pattern.VERTICAL_PULL,
            ExerciseMetadata.Pattern.CARRY);

    private ExerciseClassificationQuality() {}

    static List<Finding> assess(ExerciseClassificationDraft draft, Map<Long, ExerciseClassificationDraft> batch,
                               Map<Long, Set<Long>> progression) {
        var findings = new ArrayList<Finding>();
        var data = draft.metadata();
        missing(findings, "primaryMuscles", data.primaryMuscles());
        missing(findings, "patterns", data.patterns());
        missing(findings, "planes", data.planes());
        missing(findings, "contractions", data.contractions());
        missing(findings, "optPhases", data.optPhases());
        missing(findings, "goals", data.goals());
        missing(findings, "experience", data.experience());
        missing(findings, "functionalCapacity", data.functionalCapacity());
        missing(findings, "references", data.references());
        emptyValue(findings, "difficulty", data.difficulty());
        emptyValue(findings, "stabilityDemand", data.stabilityDemand());
        emptyValue(findings, "motorControlDemand", data.motorControlDemand());
        emptyValue(findings, "impact", data.impact());
        emptyValue(findings, "laterality", data.laterality());
        emptyValue(findings, "articulation", data.articulation());
        emptyValue(findings, "equipment", data.equipment());
        emptyValue(findings, "restrictions", data.restrictions());

        if (overlaps(data.primaryMuscles(), data.secondaryMuscles())) {
            findings.add(new Finding("MUSCLE_ROLE_OVERLAP", Severity.CONTRADICTION, "primaryMuscles", null,
                    "Os mesmos músculos estão registados como principais e secundários."));
        }
        if (data.articulation() == ExerciseMetadata.Articulation.SINGLE_JOINT && overlaps(data.patterns(), COMPOUND)) {
            findings.add(new Finding("ARTICULATION_PATTERN_CONFLICT", Severity.CONTRADICTION, "articulation", null,
                    "Um padrão multiarticular foi combinado com o tipo monoarticular."));
        }
        if (data.optPhases() != null && !data.optPhases().isEmpty()) {
            findings.add(new Finding("OPT_CONTEXT_REQUIRED", Severity.REVIEW, "optPhases", null,
                    "A etiqueta depende de variante, carga, velocidade, estabilidade, volume e capacidade funcional."));
            if (data.optPhases().contains(ExerciseMetadata.OptPhase.POWER)
                    && data.contractions() != null && data.contractions().equals(Set.of(ExerciseMetadata.Contraction.ISOMETRIC))) {
                findings.add(new Finding("POWER_ISOMETRIC_ONLY", Severity.REVIEW, "optPhases", null,
                        "Justifique o papel de uma variante exclusivamente isométrica numa prescrição de potência."));
            }
        }
        if (data.restrictions() != null && !data.restrictions().isEmpty()) {
            findings.add(new Finding("CONDITIONAL_RESTRICTION_NEEDS_DIRECT_EVIDENCE", Severity.REVIEW, "restrictions", null,
                    "As fontes gerais não demonstram uma contraindicação por condição. Exigir fonte e excerto específicos."));
            var conditions = new HashMap<String, ExerciseMetadata.RestrictionAction>();
            for (var restriction : data.restrictions()) {
                var old = conditions.putIfAbsent(restriction.conditionCode(), restriction.action());
                if (old != null && old != restriction.action()) {
                    findings.add(new Finding("CONFLICTING_CONDITIONAL_ACTION", Severity.CONTRADICTION, "restrictions", null,
                            "A mesma condição tem acções divergentes."));
                }
            }
        }
        findings.add(new Finding("GENERAL_SOURCE_SCOPE_ONLY", Severity.REVIEW, "references", null,
                "O catálogo de fontes é identificável, mas não contém um excerto que valide esta ficha ou o seu vídeo."));

        for (var relation : draft.relations().stream().sorted(Comparator.comparing(ExerciseClassificationDraft.SuggestedRelation::targetExerciseId)).toList()) {
            long targetId = relation.targetExerciseId();
            if (relation.kind() != RelationKind.EQUIVALENT) {
                long low = relation.kind() == RelationKind.REGRESSION ? targetId : draft.exerciseId();
                long high = relation.kind() == RelationKind.REGRESSION ? draft.exerciseId() : targetId;
                if (reachable(high, low, progression)) {
                    findings.add(new Finding("PROGRESSION_CYCLE", Severity.CONTRADICTION, "relations", targetId,
                            "O lote propõe progressões incompatíveis em sentidos opostos ou em ciclo."));
                }
            }
            var other = batch.get(targetId);
            if (other == null) {
                findings.add(new Finding("RELATION_TARGET_UNASSESSED", Severity.REVIEW, "relations", targetId,
                        "O ID de destino existe mas não tem perfil comparável nesta amostra."));
                continue;
            }
            assessRelation(draft, other, relation.kind(), findings);
        }

        return List.copyOf(findings);
    }

    static Map<Long, Set<Long>> progressionGraph(Collection<ExerciseClassificationDraft> drafts) {
        Map<Long, Set<Long>> result = new HashMap<>();
        for (var draft : drafts) {
            for (var relation : draft.relations()) {
                if (relation.kind() == RelationKind.EQUIVALENT) continue;
                long low = relation.kind() == RelationKind.REGRESSION ? relation.targetExerciseId() : draft.exerciseId();
                long high = relation.kind() == RelationKind.REGRESSION ? draft.exerciseId() : relation.targetExerciseId();
                result.computeIfAbsent(low, ignored -> new HashSet<>()).add(high);
            }
        }
        return result;
    }

    private static void assessRelation(ExerciseClassificationDraft source, ExerciseClassificationDraft target,
                                       RelationKind kind, List<Finding> findings) {
        var a = source.metadata();
        var b = target.metadata();
        boolean patternDifference = a.patterns() != null && !a.patterns().isEmpty()
                && b.patterns() != null && !b.patterns().isEmpty() && !overlaps(a.patterns(), b.patterns());
        if (kind == RelationKind.EQUIVALENT) {
            boolean planeDifference = a.planes() != null && !a.planes().isEmpty()
                    && b.planes() != null && !b.planes().isEmpty() && !overlaps(a.planes(), b.planes());
            boolean unilateralVsBilateral = a.laterality() == ExerciseMetadata.Laterality.UNILATERAL
                    && b.laterality() == ExerciseMetadata.Laterality.BILATERAL
                    || b.laterality() == ExerciseMetadata.Laterality.UNILATERAL
                    && a.laterality() == ExerciseMetadata.Laterality.BILATERAL;
            boolean different = patternDifference || planeDifference || unilateralVsBilateral;
            findings.add(new Finding(different ? "EQUIVALENCE_BIOMECHANICAL_CONFLICT" : "EQUIVALENCE_NOT_DEMONSTRATED",
                    different ? Severity.CONTRADICTION : Severity.REVIEW, "relations", target.exerciseId(),
                    different ? "Os perfis divergem no padrão, no plano ou na lateralidade."
                            : "Perfis semelhantes não comprovam equivalência de amplitude, carga ou estabilidade."));
            return;
        }
        boolean uncertain = source.uncertainFields().contains("difficulty") || target.uncertainFields().contains("difficulty");
        if (patternDifference || a.difficulty() == null || b.difficulty() == null || uncertain) {
            findings.add(new Finding("PROGRESSION_CONTEXT_UNCONFIRMED", Severity.REVIEW, "relations", target.exerciseId(),
                    "A direção da relação exige confirmação do padrão, da dificuldade e da variante."));
        } else {
            int difference = b.difficulty().compareTo(a.difficulty());
            if ((kind == RelationKind.REGRESSION && difference > 0) || (kind == RelationKind.PROGRESSION && difference < 0)) {
                findings.add(new Finding("PROGRESSION_DIFFICULTY_INVERTED", Severity.CONTRADICTION, "relations", target.exerciseId(),
                        "A comparação da dificuldade aponta no sentido oposto ao tipo da relação."));
            }
        }
    }

    private static boolean reachable(long from, long to, Map<Long, Set<Long>> progression) {
        var pending = new ArrayDeque<Long>();
        var visited = new HashSet<Long>();
        pending.push(from);
        while (!pending.isEmpty()) {
            long candidate = pending.pop();
            if (candidate == to) return true;
            if (visited.add(candidate)) pending.addAll(progression.getOrDefault(candidate, Set.of()));
        }
        return false;
    }

    private static boolean overlaps(Set<?> first, Set<?> second) {
        return first != null && second != null && !Collections.disjoint(first, second);
    }

    private static void missing(List<Finding> findings, String field, Collection<?> values) {
        if (values == null || values.isEmpty()) {
            findings.add(new Finding("REVIEW_FIELD_INCOMPLETE", Severity.MISSING, field, null,
                    "Não foi fornecida uma classificação para este campo. Confirmar a aplicabilidade."));
        }
    }

    private static void emptyValue(List<Finding> findings, String field, Object value) {
        if (value == null) {
            findings.add(new Finding("REVIEW_FIELD_INCOMPLETE", Severity.MISSING, field, null,
                    "Não foi fornecida uma classificação para este campo."));
        }
    }
}
