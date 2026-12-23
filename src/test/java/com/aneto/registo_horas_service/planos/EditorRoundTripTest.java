package com.aneto.registo_horas_service.planos;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorRoundTripTest {
    @Test
    void preservesPreviousLoadsAndDoesNotInventValuesOnLegacyPlans() throws Exception {
        var mapper = new ObjectMapper();
        var input = mapper.createObjectNode();
        var exercises = input.putArray("plan").addObject().put("day", "A").putArray("exercises");
        for (int i = 1; i <= 12; i++) {
            var exercise = exercises.addObject().put("order", i).put("exerciseId", i)
                    .put("sets", "4").put("reps", "10").put("notas", "Nota " + i)
                    .put("cargaAtual", "25").put("cargaSugerida", "30");
            if (i > 1) exercise.put("cargaAnterior", "20");
        }
        var dto = mapper.treeToValue(input, TrainingPlanResponse.class);
        var saved = mapper.valueToTree(dto).at("/plan/0/exercises");
        assertEquals(12, saved.size());
        assertFalse(saved.get(0).has("cargaAnterior"));
        for (int i = 0; i < exercises.size(); i++) {
            var actual = saved.get(i);
            exercises.get(i).fields().forEachRemaining(field ->
                    assertEquals(field.getValue().asText(), actual.get(field.getKey()).asText()));
        }
    }
}
