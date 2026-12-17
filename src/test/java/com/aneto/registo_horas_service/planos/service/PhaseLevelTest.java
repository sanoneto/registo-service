package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase.*;

class PhaseLevelTest {
    static final ObjectMapper JSON = new ObjectMapper();
    static ExerciseMetadata fixture(boolean extended) {
        ObjectNode node = JSON.valueToTree(ExerciseMetadataServiceTest.fixture());
        node.put("difficulty","LOW");
        node.putArray("experience").add("MODERATE").add("HIGH");
        if (extended) node.putArray("eligibilityExtensions").addObject()
                .put("phase","STABILIZATION_ENDURANCE").put("level","LOW");
        return JSON.convertValue(node, ExerciseMetadata.class);
    }

    @Test void oldJsonAndNewPairsDoNotCreateACrossProduct() {
        var old = fixture(false);
        assertFalse(JSON.valueToTree(old).has("eligibilityExtensions"));
        for(long id : List.of(42L,52L,123L)) {
            assertTrue(ExerciseEligibilityFilter.allowed(id, old, STRENGTH_ENDURANCE, Level.MODERATE));
            assertFalse(ExerciseEligibilityFilter.allowed(id, old, STABILIZATION_ENDURANCE, Level.LOW));
            var extended = fixture(true);
            assertTrue(ExerciseEligibilityFilter.allowed(id, extended, STABILIZATION_ENDURANCE, Level.LOW));
            assertFalse(ExerciseEligibilityFilter.allowed(id, extended, STRENGTH_ENDURANCE, Level.LOW));
            assertFalse(ExerciseEligibilityFilter.allowed(id, extended, STABILIZATION_ENDURANCE, Level.HIGH));
            assertTrue(ExerciseEligibilityFilter.allowed(id, extended, STRENGTH_ENDURANCE, Level.HIGH));
        }
    }

    @Test void cannotClaimExplosiveObservationForBackSquat() {
        assertTrue(ExerciseEligibilityFilter.powerObservationIssue("nasm_potencia",
                Set.of(Preparation.FAST_FORCE_CONTROL),Map.of(49L,1L),
                mock(ExerciseCatalogMetadataRepository.class)).isPresent());
        assertFalse(ExerciseEligibilityFilter.roleAllowed(49, POWER, Role.POWER));
        assertTrue(ExerciseEligibilityFilter.roleAllowed(49, POWER, Role.STRENGTH));
        assertTrue(ExerciseEligibilityFilter.roleAllowed(190, POWER, Role.POWER));
    }

    @Test void professionalExtensionRequiresStrengthFirstAndAnActualPair() {
        var repo = mock(ExerciseCatalogMetadataRepository.class);
        var registry = new ProtocolRegistry();
        var policy = new OptPhasePolicy(registry,repo);
        var rule = registry.forPhase(POWER);
        var rows = new ArrayList<ExerciseCatalogMetadata>();
        for(long id : List.of(49L,190L)){
            var row = new ExerciseCatalogMetadata(id);
            row.setState(ExerciseCatalogMetadata.State.VERIFIED);
            ObjectNode node = JSON.valueToTree(fixture(false));
            node.putArray("patterns").add("SQUAT");
            node.putArray("primaryMuscles").add("QUADRICEPS");
            node.putArray("eligibilityExtensions").addObject().put("phase","POWER").put("level","HIGH");
            row.setMetadata(JSON.convertValue(node,ExerciseMetadata.class));
            rows.add(row);
        }
        when(repo.findAllById(any())).thenReturn(rows);
        var ready = new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED, Goal.POWER,rule.preparation(),
                Capacity.INDEPENDENT,Collections.nCopies(2,new OptPhasePolicy.Observation(true,true,true)));
        var strength=rule.sequence().getFirst();
        var power=rule.sequence().getLast();
        java.util.function.BiFunction<Long,Long,OptPhasePolicy.Result> check = (first,second)->{
            var doses=new ArrayList<OptPhasePolicy.ExerciseDose>();
            doses.add(new OptPhasePolicy.ExerciseDose(first,0,Role.STRENGTH,3,2,strength.tempo(),85,false));
            if(second!=null)doses.add(new OptPhasePolicy.ExerciseDose(second,0,Role.POWER,3,8,power.tempo(),null,true));
            var session=new OptPhasePolicy.Session(List.of(new OptPhasePolicy.Block(doses,0,120)));
            return policy.assess(new OptPhasePolicy.Assessment(rule.id(),ready,Set.of(Equipment.DUMBBELL,Equipment.BENCH),
                    Set.of(),List.of(session,session),Level.HIGH));
        };
        var ok=check.apply(49L,190L);
        assertTrue(ok.valid(), ok.issues().toString());
        assertFalse(check.apply(49L,null).valid());
        assertTrue(check.apply(190L,49L).issues().stream().anyMatch(x->x.endsWith("STRENGTH_ONLY_VARIANT")));
    }
}
