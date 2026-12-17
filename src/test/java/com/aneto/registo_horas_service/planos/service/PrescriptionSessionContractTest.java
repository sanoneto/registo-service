package com.aneto.registo_horas_service.planos.service;
import com.aneto.registo_horas_service.planos.dto.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PrescriptionSessionContractTest {
    private final TrainingDay day = new TrainingDay("A", List.of(
            TrainingExercise.builder().name("Fixture").sets("1").reps("8").build()));

    private com.fasterxml.jackson.databind.JsonNode close(String result) {
        String active = """
            {"entries":[{"name":"Fixture","number":1,"targetReps":"8"%s}]}
            """.formatted(result.isEmpty() ? "" : ",\"result\":" + result);
        return PrescriptionSessionContract.check(day, "{\"completed\":[],\"active\":" + active + "}",
                "{\"completed\":[" + active + "]}");
    }

    @Test void partialDoesNotGenerateObservation() { assertNull(close("")); }
    @Test void skippedIsNotAnUnknownResult() { assertNotNull(close("{\"status\":\"skipped\"}")); }
    @Test void completeIsReturnedOnce() {
        assertEquals(1, close("{\"status\":\"recorded\",\"reps\":8,\"load\":\"12,5\"}").size());
    }
    @Test void invalidLoadsAreRejectedBeforeRecording() {
        assertThrows(IllegalArgumentException.class,
                () -> close("{\"status\":\"recorded\",\"reps\":8,\"load\":\"1501\"}"));
    }
}
