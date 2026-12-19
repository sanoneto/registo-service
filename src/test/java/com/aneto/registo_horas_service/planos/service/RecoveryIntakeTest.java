package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake;
import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryIntakeTest {
    private final ObjectMapper mapper = new ObjectMapper();
    @Test void legacyRequest() throws Exception {
        assertEquals(Recovery.NORMAL, mapper.readValue("{}", PrescriptionIntake.class).initialRecovery());
    }
    @Test void declaredReduction() throws Exception {
        assertEquals(Recovery.REDUCED, mapper.readValue("{\"recovery\":\"REDUCED\"}", PrescriptionIntake.class).initialRecovery());
    }
    @Test void invalidValue() {
        assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,
                () -> mapper.readValue("{\"recovery\":\"WRONG\"}", PrescriptionIntake.class));
    }
}
