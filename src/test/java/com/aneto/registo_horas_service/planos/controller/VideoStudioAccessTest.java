package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.VideoStudioService;
import com.aneto.registo_horas_service.planos.service.VideoStudioService.Stage;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class VideoStudioAccessTest {
    @Test
    void adminWithoutSpecialistCannotDecide() {
        var access = mock(TrainingExecutionAuthorization.class);
        var studio = mock(VideoStudioService.class);
        var actor = mock(Authentication.class);
        when(access.requireIdentity(actor)).thenReturn("admin");
        when(access.hasRole(actor,"ADMIN")).thenReturn(true);
        doThrow(new AccessDeniedException("ESPECIALISTA")).when(access).requireSpecialist(actor);
        var controller = new VideoStudioController(access,studio);
        for (Stage stage : Stage.values()) {
            var decision = new VideoStudioController.Decision("",1L,stage,"Teste");
            assertThrows(AccessDeniedException.class, () -> controller.review(667L,"a".repeat(64),decision,actor));
        }
        verifyNoInteractions(studio);
    }
    @Test
    void specialistCanReadThePreviewHeaderAcrossOrigins() {
        var access = mock(TrainingExecutionAuthorization.class);
        var studio = mock(VideoStudioService.class);
        var actor = mock(Authentication.class);
        when(access.requireIdentity(actor)).thenReturn("specialist");
        when(access.hasRole(actor,"ESPECIALISTA")).thenReturn(true);
        var controller = new VideoStudioController(access,studio);
        var response = controller.preview(999991L,"a".repeat(64),actor);
        var headers = response.getHeaders();
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of("X-Studio-Preview"),
                headers.getAccessControlExposeHeaders());
        org.junit.jupiter.api.Assertions.assertNotNull(headers.getFirst("X-Studio-Preview"));
        org.junit.jupiter.api.Assertions.assertEquals("no-store",headers.getCacheControl());
    }
}
