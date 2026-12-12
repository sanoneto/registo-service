package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.modelos.TrainingValidator;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExerciseCatalogIdentityTest {
    private final ExerciseVideoService catalog = mock(ExerciseVideoService.class);
    private final TrainingValidator validator = new TrainingValidator(catalog);
    private final ExerciseCatalogItemDTO canonical = new ExerciseCatalogItemDTO(
            "Remada", "COSTAS", null, "https://example.invalid/video", null, 33L);

    @Test
    void explicitIdResolvesTheCanonicalEntryAndRejectsAnUnrelatedId() {
        when(catalog.getCatalogItem(33L)).thenReturn(Optional.of(canonical));
        var input = TrainingExercise.builder().exerciseId(33L).name("Remada").build();
        var result = validator.enrichExercise(input, Set.of("Remada"), null);
        assertEquals(33L, result.getExerciseId());
        assertEquals(canonical.videoUrl(), result.getVideoUrl());
        input.setExerciseId(34L);
        assertThrows(IllegalArgumentException.class, () -> validator.enrichExercise(input, Set.of("Remada"), null));
        verify(catalog, never()).getCatalogItem("Remada");
    }

    @Test
    void oldPlanWithoutIdResolvesByExactName() {
        when(catalog.getCatalogItem("Remada")).thenReturn(Optional.of(canonical));
        var result = validator.enrichExercise(TrainingExercise.builder().name("Remada").build(), Set.of("Remada"), null);
        assertEquals(33L, result.getExerciseId());
        assertEquals(canonical.videoUrl(), result.getVideoUrl());
    }
    @Test
    void zeroAndTrailingSpaceStayAddressableById() {
        var item = new ExerciseCatalogItemDTO("Fixture with space ", "CORE", null, "video", null, 0L);
        when(catalog.getCatalogItem(0L)).thenReturn(Optional.of(item));
        var input = TrainingExercise.builder().exerciseId(0L).name("Fixture with space").build();
        var result = validator.enrichExercise(input, Set.of(), null);
        assertEquals(0L, result.getExerciseId());
        assertEquals("Fixture with space ", result.getName());
    }
}
