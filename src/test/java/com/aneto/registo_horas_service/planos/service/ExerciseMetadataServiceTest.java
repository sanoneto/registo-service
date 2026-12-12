package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.Relation;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import static com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.RelationKind.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExerciseMetadataServiceTest {
    private final ExerciseRepository exercises = mock(ExerciseRepository.class);
    private final ExerciseCatalogMetadataRepository metadata = mock(ExerciseCatalogMetadataRepository.class);
    private final ExerciseCatalogChangeRepository changes = mock(ExerciseCatalogChangeRepository.class);
    private final ExerciseMetadataService service = new ExerciseMetadataService(exercises, metadata, changes, new ObjectMapper());

    static ExerciseMetadata fixture() {
        return new ExerciseMetadata(Set.of(Muscle.PECTORALS), Set.of(Muscle.TRICEPS), Set.of(Pattern.HORIZONTAL_PUSH),
                Set.of(Plane.TRANSVERSE), Set.of(Equipment.DUMBBELL, Equipment.BENCH),
                Set.of(Set.of(Equipment.RESISTANCE_BAND)), Level.MODERATE, Level.LOW, Level.MODERATE, Level.LOW,
                Laterality.BILATERAL, Set.of(Contraction.CONCENTRIC, Contraction.ECCENTRIC), Articulation.MULTI_JOINT,
                Set.of(OptPhase.STRENGTH_ENDURANCE), Set.of(Goal.STRENGTH), Set.of(Level.MODERATE),
                Set.of(Capacity.INDEPENDENT), Set.of(new Restriction("FIXTURE_LIMIT", RestrictionAction.EXCLUDE, "Synthetic fixture")),
                Set.of("Synthetic reference for the test"));
    }

    @Test
    void evaluatesEquipmentAlternativesAndConditionalRestrictions() {
        var proposal = fixture();
        assertFalse(ExerciseMetadataService.evaluate(proposal, Set.of(Equipment.DUMBBELL), Set.of()).equipmentAvailable());
        assertTrue(ExerciseMetadataService.evaluate(proposal, Set.of(Equipment.BENCH, Equipment.DUMBBELL), Set.of()).equipmentAvailable());
        var alternative = ExerciseMetadataService.evaluate(proposal, Set.of(Equipment.RESISTANCE_BAND), Set.of("FIXTURE_LIMIT"));
        assertTrue(alternative.equipmentAvailable());
        assertEquals(RestrictionAction.EXCLUDE, alternative.matchedRestrictions().iterator().next().action());
        assertTrue(ExerciseMetadataService.evaluate(proposal, Set.of(), Set.of("OTHER")).matchedRestrictions().isEmpty());
    }

    @Test
    void aiProposalCannotVerifyAndReclassificationRequiresFreshReview() {
        var row = new ExerciseCatalogMetadata(5L);
        row.setState(State.VERIFIED);
        row.setRevision(3);
        when(exercises.findById(5L)).thenReturn(Optional.of(Exercises.builder().id(5L).name("Fixture").build()));
        when(metadata.findById(5L)).thenReturn(Optional.of(row));
        when(metadata.saveAndFlush(row)).thenReturn(row);
        var proposed = service.propose(5L, 3L, fixture(), Set.of(), ExerciseMetadataService.ProposalSource.AI, "AI fixture", "admin");
        assertEquals(State.PROPOSED, proposed.state());
        assertThrows(ResponseStatusException.class, () -> service.check(5L, Set.of(), Set.of()));
        assertThrows(ResponseStatusException.class, () -> service.review(5L, 2L, State.VERIFIED, "stale", "admin"));
        assertEquals(State.VERIFIED, service.review(5L, 3L, State.VERIFIED, "manual fixture", "admin").state());
        verify(changes, times(2)).save(any());
    }

    @Test
    void rejectsSelfMissingAndConflictingRelations() {
        when(exercises.findById(5L)).thenReturn(Optional.of(Exercises.builder().id(5L).name("Fixture").build()));
        when(exercises.findAllById(any())).thenReturn(List.of());
        for (Set<Relation> invalid : List.of(Set.of(new Relation(5L, REGRESSION)),
                Set.of(new Relation(9L, PROGRESSION)), Set.of(new Relation(8L, REGRESSION), new Relation(8L, EQUIVALENT)))) {
            assertThrows(IllegalArgumentException.class, () ->
                    service.propose(5L, 0, fixture(), invalid, ExerciseMetadataService.ProposalSource.MANUAL, "proposal", "admin"));
        }
        verify(changes, never()).save(any());
    }
}
