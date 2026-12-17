package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TechnicalCatalogueTest {
    private final Exercises exercise=Exercises.builder().id(12004L).name("CURL / Bicep com Halteres")
        .clinicalIndications("BRACOS,BICEPS,HALTERES,FLEXAO_COTOVELO,HIPERTROFIA").build();
    private final ExerciseCatalogMetadata row=new ExerciseCatalogMetadata();
    private final ExerciseClassificationProposalRepository proposals=mock(ExerciseClassificationProposalRepository.class);
    private final ExerciseRepository inventory=mock(ExerciseRepository.class);
    private final TechnicalCatalogue technical=new TechnicalCatalogue(proposals,inventory,null);
    private final com.fasterxml.jackson.databind.node.ObjectNode proposal=new ObjectMapper().createObjectNode();
    TechnicalCatalogueTest(){
        row.setExerciseId(exercise.getId());
        var m=proposal.putObject("metadata");
        m.putArray("primaryMuscles").add("BICEPS");
        m.putArray("equipment").add("DUMBBELL");
    }
    @Test void equipmentForOldCardsRespectsEvidenceWithoutApproval(){
        when(proposals.latestDecisions()).thenReturn(List.of(
            new ExerciseClassificationProposal(null,exercise.getId(),"test",null,"test",null,proposal)));
        assertEquals(Map.of(exercise.getId(),"DUMBBELL"),technical.displayEquipment(List.of(exercise),List.of(row)));
        assertEquals(ExerciseCatalogMetadata.State.PENDING_REVIEW,row.getState());
        row.setState(ExerciseCatalogMetadata.State.REJECTED);
        assertTrue(technical.displayEquipment(List.of(exercise),List.of(row)).isEmpty());
    }
    @Test void optionalMatDoesNotBecomeRequiredOrApplyToUnknownVariants(){
        var type=com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.class;
        var meta=mock(type,org.mockito.Mockito.CALLS_REAL_METHODS);
        when(meta.equipment()).thenReturn(Set.of());
        when(meta.alternativeEquipment()).thenReturn(Set.of());
        when(meta.references()).thenReturn(Set.of("https://www.acefitness.org/resources/everyone/exercise-library/14/bird-dog/"));
        when(meta.laterality()).thenReturn(Laterality.ALTERNATING);
        when(meta.patterns()).thenReturn(Set.of(Pattern.ANTI_EXTENSION,Pattern.ANTI_ROTATION));
        assertEquals("Peso corporal · Colchão opcional",meta.equipmentForDisplay(71));
        assertEquals("",meta.equipmentForDisplay(86));
        assertTrue(meta.equipment().isEmpty());
    }
    @Test void videoIndependentAndVersionPinned(){
        var v=technical.resolve(exercise,row,proposal);
        assertNotNull(v);
        assertTrue(TechnicalCatalogue.inferred(v.revision()));
        exercise.setVideoUrl("other");
        assertEquals(v,technical.resolve(exercise,row,proposal));
        when(inventory.findById(exercise.getId())).thenReturn(Optional.of(exercise));
        when(proposals.findFirstByExerciseIdOrderByIdDesc(exercise.getId())).thenReturn(Optional.of(
            new ExerciseClassificationProposal(null,exercise.getId(),"test",null,"test",null,proposal)));
        assertNotNull(technical.current(row,v.revision()));
        row.setRevision(1);
        assertNull(technical.current(row,v.revision()));
        row.setState(ExerciseCatalogMetadata.State.REJECTED);
        assertNull(technical.resolve(exercise,row,proposal));
    }
    @Test void insufficientOrConflictingEvidence(){
        assertNull(technical.resolve(exercise,row,null));
        proposal.withObject("/metadata").putArray("equipment").add("MACHINE");
        assertNull(technical.resolve(exercise,row,proposal));
        proposal.withObject("/metadata").putArray("equipment").add("DUMBBELL");
        proposal.withObject("/metadata").putArray("restrictions").add("PAIN");
        assertNull(technical.resolve(exercise,row,proposal));
    }
    @Test void newExerciseAndIndividualGates(){
        var repo=mock(ExerciseCatalogMetadataRepository.class);
        var filter=new ExerciseEligibilityFilter(repo,inventory);
        filter.technical=technical;
        when(repo.findAll()).thenReturn(List.of(row));
        when(inventory.findAll()).thenReturn(List.of(exercise));
        when(proposals.latestDecisions()).thenReturn(List.of(new ExerciseClassificationProposal(null,exercise.getId(),"test",null,"test",null,proposal)));
        var rule=new ProtocolRegistry().require("nasm_hipertrofia");
        assertEquals(Set.of(12004L),filter.eligible(ctx(Set.of(Equipment.DUMBBELL),Set.of()),rule).keySet());
        assertTrue(filter.eligible(ctx(Set.of(),Set.of()),rule).isEmpty());
        assertTrue(filter.eligible(ctx(Set.of(Equipment.DUMBBELL),Set.of("PAIN")),rule).isEmpty());
        assertEquals(ExerciseCatalogMetadata.State.PENDING_REVIEW,row.getState());
        exercise.setArchived(true);
        assertTrue(filter.eligible(ctx(Set.of(Equipment.DUMBBELL),Set.of()),rule).isEmpty());
    }
    private Context ctx(Set<Equipment> gear,Set<String> conditions){
        return new Context("nasm_hipertrofia",new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED,
           Goal.HYPERTROPHY,Set.of(ProtocolRegistry.Preparation.STABILITY_UNDER_LOAD),Capacity.INDEPENDENT,List.of()),
           Level.HIGH,Recovery.NORMAL,gear,conditions,List.of(),Set.of(),Set.of(),Map.of(),Set.of());
    }
}
