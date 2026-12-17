package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogChange;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogChangeRepository;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService.Entry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
@RequiredArgsConstructor
class CatalogueRevisionCompatibility {
    private final ExerciseCatalogChangeRepository changes;
    private final ObjectMapper json;

    // Only for execution of a previously persisted prescription. New prescriptions require exact revisions.
    boolean accepts(ExerciseCatalogMetadata current, long pinned) {
        if (current == null || current.getState() != State.VERIFIED || current.getMetadata() == null || pinned < 0)
            return false;
        long distance = current.getRevision() - pinned;
        if (distance == 0) return true;
        // Five phases x three levels, with one proposal and one professional decision per extension.
        if (distance < 2 || distance > 30 || distance % 2 != 0) return false;
        var entries = changes.findByExerciseIdOrderByIdDesc(current.getExerciseId(),
                PageRequest.of(0, (int) distance + 1)).getContent();
        if (entries.size() != distance + 1) return false;
        Entry newer = null;
        for (int i = 0; i < entries.size(); i++) {
            var event = entries.get(i);
            boolean decision = i % 2 == 0;
            var entry = read(event, current.getRevision() - i, decision);
            if (entry == null || !Objects.equals(entry.id(), current.getExerciseId())) return false;
            if (newer == null) {
                if (!current.getMetadata().equals(entry.metadata()) || !current.getRelations().equals(entry.relations()))
                    return false;
            } else if (!sameIdentity(newer, entry) || (decision
                    ? !strictExtension(entry.metadata(), newer.metadata())
                    : !entry.metadata().equals(newer.metadata()))) return false;
            newer = entry;
        }
        return true;
    }

    private Entry read(ExerciseCatalogChange event, long revision, boolean verified) {
        if (!(event.getSnapshot() instanceof ObjectNode snapshot) || !snapshot.path("revision").isIntegralNumber()
                || snapshot.path("revision").asLong() != revision || event.getActor() == null || event.getActor().isBlank()
                || event.getChangedAt() == null) return null;
        if (verified) {
            if (!"VERIFIED".equals(event.getAction()) || event.getDetail() == null || event.getDetail().isBlank()
                    || !snapshot.path("approvedProposalRevision").isIntegralNumber()
                    || snapshot.path("approvedProposalRevision").asLong() != revision - 1) return null;
        } else if (!"MANUAL_PROPOSAL".equals(event.getAction()) && !"AI_PROPOSAL".equals(event.getAction())) return null;
        var copy = snapshot.deepCopy();
        copy.remove("approvedProposalRevision");
        try {
            var entry = json.treeToValue(copy, Entry.class);
            return entry.state() == (verified ? State.VERIFIED : State.PROPOSED)
                    && entry.metadata() != null && entry.relations() != null
                    && Objects.equals(event.getExerciseId(), entry.id()) ? entry : null;
        } catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException invalid) {
            return null;
        }
    }

    private static boolean sameIdentity(Entry a, Entry b) {
        return Objects.equals(a.name(), b.name()) && Objects.equals(a.category(), b.category())
                && Objects.equals(a.subcategory(), b.subcategory()) && Objects.equals(a.videoReference(), b.videoReference())
                && a.relations().equals(b.relations());
    }

    private static boolean strictExtension(ExerciseMetadata before, ExerciseMetadata after) {
        return after.eligibilityExtensions().size() > before.eligibilityExtensions().size()
                && after.eligibilityExtensions().containsAll(before.eligibilityExtensions())
                && before.withoutExtensions().equals(after.withoutExtensions());
    }
}
