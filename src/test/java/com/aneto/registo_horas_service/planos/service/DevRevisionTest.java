package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.service.DevPrescriptionGeneration.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.DayOfWeek;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DevRevisionTest {
    Plan plan(long id, int reps) {
        var dose = new OptPhasePolicy.ExerciseDose(id, 1, ProtocolRegistry.Role.CONTROL,
                1, reps, ProtocolRegistry.Tempo.CONTROLLED_421, 50, false);
        var block = new Block(Purpose.WORK, List.of(new Item(dose, 0)), 0, 45);
        return new Plan("opt", "policy", List.of(new Session(DayOfWeek.MONDAY, List.of(block))));
    }

    @Test void changeScope() {
        var base = plan(1,12);
        DevPrescriptionGeneration.validateChange(new Revision(Operation.EDIT,base,plan(1,13)));
        DevPrescriptionGeneration.validateChange(new Revision(Operation.SUBSTITUTE,base,plan(2,12)));
        DevPrescriptionGeneration.validateChange(new Revision(Operation.IMPORT,base,plan(3,14)));
        assertThrows(ResponseStatusException.class, () -> DevPrescriptionGeneration.validateChange(
                new Revision(Operation.EDIT,base,plan(2,12))));
        assertThrows(ResponseStatusException.class, () -> DevPrescriptionGeneration.validateChange(
                new Revision(Operation.SUBSTITUTE,base,plan(1,13))));
    }

    @Test void sessionMustMatchDoseAndPreserveHistory() {
        var day = TrainingDay.builder().day("A").exercises(List.of(TrainingExercise.builder()
                .name("fixture").sets("1").reps("12").build())).build();
        String old = "{\"completed\":[]}";
        String start = """
            {"completed":[],"active":{"entries":[{"name":"fixture","number":1,"targetReps":"12"}]}}
            """;
        PrescriptionSessionContract.check(day, old, start);
        String partial = """
            {"completed":[{"entries":[{"name":"fixture","number":1,"targetReps":"12"}]}]}
            """;
        PrescriptionSessionContract.check(day, start, partial);
        PrescriptionSessionContract.check(day, partial, start);
        assertThrows(IllegalArgumentException.class, () -> PrescriptionSessionContract.check(day, partial, old));
        assertThrows(IllegalArgumentException.class, () -> PrescriptionSessionContract.check(day, old, start.replace("12","20")));
        assertThrows(IllegalArgumentException.class, () -> PrescriptionSessionContract.check(day, start, old));
        assertThrows(IllegalArgumentException.class, () -> PrescriptionSessionContract.check(day, "{\"completed\":[{}]}", old));
    }
}
