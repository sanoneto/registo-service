package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.controller.ExerciseMetadataAdminController.Proposal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import java.io.File;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** Offline transport check. Input is emitted by eligibility-wire.test.mjs with PHASE71_WIRE=1. */
public final class EligibilityWireContract {
    public static void main(String[] args) throws Exception {
        var mapper = new ObjectMapper();
        var wire = mapper.readTree(new File(args[0]));
        var legacy = mapper.treeToValue(wire.required("legacy"), Proposal.class);
        var proposal = mapper.treeToValue(wire.required("proposal"), Proposal.class);
        var intake = mapper.treeToValue(wire.required("profile"), UserProfileRequest.class).getPrescriptionIntake();
        var revision = mapper.treeToValue(wire.required("revision"), DevPrescriptionGeneration.Revision.class);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validation = factory.getValidator();
            assertTrue(validation.validate(proposal).isEmpty());
            assertTrue(validation.validate(revision).isEmpty());
            assertTrue(validation.validate(intake).isEmpty());
        }
        var m = proposal.metadata();
        assertEquals(legacy.metadata(),m.withoutExtensions());
        assertTrue(ExerciseEligibilityFilter.allowed(9001,m,OptPhase.STABILIZATION_ENDURANCE,Level.LOW));
        assertFalse(ExerciseEligibilityFilter.allowed(9001,m,OptPhase.MUSCULAR_DEVELOPMENT,Level.LOW));
        assertTrue(ExerciseEligibilityFilter.allowed(9001,m,OptPhase.MUSCULAR_DEVELOPMENT,Level.HIGH));
        assertEquals(Map.of(190L,6L),intake.observedPowerRevisions());
        assertEquals(DevPrescriptionGeneration.Operation.EDIT,revision.operation());
        var before = revision.expected().sessions().getFirst().blocks().getFirst();
        var after = revision.proposed().sessions().getFirst().blocks().getFirst();
        assertEquals(120,before.restAfterRoundSeconds());
        assertEquals(150,after.restAfterRoundSeconds());
        assertEquals(before.items(),after.items());
        var strength=after.items().getFirst().dose();
        var power=after.items().getLast().dose();
        assertEquals(49L,strength.exerciseId());
        assertEquals(ProtocolRegistry.Role.STRENGTH,strength.role());
        assertFalse(strength.lowLoadHighVelocityObserved());
        assertEquals(190L,power.exerciseId());
        assertEquals(ProtocolRegistry.Role.POWER,power.role());
        assertEquals(intake.observedPowerRevisions().get(power.exerciseId()).longValue(),power.catalogRevision());
        assertTrue(power.lowLoadHighVelocityObserved());
        assertNull(power.percent1rm());
        assertEquals(revision,mapper.readValue(mapper.writeValueAsBytes(revision),DevPrescriptionGeneration.Revision.class));
        assertEquals(proposal,mapper.readValue(mapper.writeValueAsBytes(proposal),Proposal.class));
        System.out.println("PASS: legacy, phase x level, specialist observation, strength and power, JSON round-trip");
    }
}
