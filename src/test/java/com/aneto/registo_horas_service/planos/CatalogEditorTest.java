package com.aneto.registo_horas_service.planos;

import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.ExerciseVideoServiceImpl;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogEditorTest {
    @Test void catalogAndLookupPreserveEquipmentWithoutExposingBlockedVideo() {
        var repo = mock(ExerciseRepository.class);
        var metadata = mock(ExerciseCatalogMetadataRepository.class);
        var reviews = mock(ExerciseVideoReviewService.class);
        var service = new ExerciseVideoServiceImpl(null, repo, metadata, reviews, null);
        var ex = Exercises.builder().name("Teste").category("Pernas").id(7L)
                .videoUrl("https://youtu.be/01234567890").clinicalIndications("TAG").build();
        var row = mock(ExerciseRepository.ProfessionalRow.class);
        when(row.getId()).thenReturn(7L);
        when(row.getEquipment()).thenReturn("Halteres");
        when(repo.professionalRows()).thenReturn(List.of(row));
        when(repo.findAll()).thenReturn(List.of(ex));
        when(repo.findById(7L)).thenReturn(Optional.of(ex));
        when(repo.catalogEquipment(7L)).thenReturn(Optional.of("Halteres"));
        when(reviews.statuses(any())).thenReturn(Map.of(7L, new ExerciseVideoReviewService.Status(
                7L, "", ExerciseVideoReview.State.UNAVAILABLE, 1L, true)));
        var item = service.getExerciseCatalog().getFirst();
        assertEquals(item, service.getCatalogItem(7L).orElseThrow());
        assertEquals("Halteres", item.equipment());
        assertEquals("", item.videoUrl());
        when(repo.professionalRows()).thenReturn(List.of());
        assertNull(service.getExerciseCatalog().getFirst().equipment());
    }
}
