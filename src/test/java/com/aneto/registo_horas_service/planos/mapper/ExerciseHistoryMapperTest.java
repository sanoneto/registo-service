package com.aneto.registo_horas_service.planos.mapper;

import com.aneto.registo_horas_service.planos.dto.ExerciseHistoryEntity;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ExerciseHistoryMapperTest {
    @Test void preservesExerciseAndRecordedWeight() {
        var entry = ExerciseHistoryEntity.builder().exerciseName("Remada").cargaSugerida("14").build();
        var result = Mappers.getMapper(ExerciseHistoryMapper.class).toResponse(entry);
        assertEquals("Remada", result.name());
        assertEquals("14", result.weight());
    }
}
