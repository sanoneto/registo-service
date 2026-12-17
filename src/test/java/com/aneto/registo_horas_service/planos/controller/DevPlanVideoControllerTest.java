package com.aneto.registo_horas_service.planos.controller;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DevPlanVideoControllerTest {
    @Test void exactLegacyMatchWithoutEditing() {
        var row=Exercises.builder().id(1L).name("Press").videoUrl("exercicios/press.mp4").build();
        var ex=TrainingExercise.builder().name("Press").videoUrl("https://cdn.liveproact.com/exercicios/press.mp4").build();
        assertSame(row,DevPlanVideoController.resolve(ex,List.of(row)).orElseThrow());
        assertNull(ex.getExerciseId());
        assertTrue(DevPlanVideoController.resolve(ex,List.of(row,row)).isEmpty());
        assertTrue(DevPlanVideoController.resolve(ex.toBuilder().exerciseId(2L).build(),List.of(row)).isEmpty());
        assertTrue(DevPlanVideoController.resolve(ex.toBuilder().name("Other").build(),List.of(row)).isEmpty());
        assertTrue(DevPlanVideoController.resolve(ex.toBuilder().videoUrl("exercicios/other.mp4").build(),List.of(row)).isEmpty());
    }
    @Test void canonicalYoutubeOnly(){
        assertEquals("yt:ab_c-123456",DevPlanVideoController.key("https://www.youtube.com/shorts/ab_c-123456"));
        assertEquals("yt:ab_c-123456",DevPlanVideoController.key("https://www.youtube.com/watch?v=ab_c-123456"));
    }
    @Test void rejectsExternalAndUnsafeReferences(){
        for(String url:List.of("exercicios/../a.mp4","exercicios/%2fa.mp4","https://cdn.liveproact.com.example.org/exercicios/a.mp4","javascript:alert(1)","https://www.youtube.com/watch?v=ab_c-123456&next=x"))
            assertNull(DevPlanVideoController.key(url));
    }
}
