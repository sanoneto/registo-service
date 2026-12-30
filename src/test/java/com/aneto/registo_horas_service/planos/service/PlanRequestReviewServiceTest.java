package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.request.WeeklyPreferences;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class PlanRequestReviewServiceTest {
    @Test void invalidScheduleDoesNotStartCommandOrConsumeQuota() {
        var profile = UserProfileRequest.builder().frequencyPerWeek(2)
                .weeklyPreferences(new WeeklyPreferences(List.of(List.of("PEITO")), "")).build();
        var authorization = mock(TrainingExecutionAuthorization.class);
        var actor = mock(Authentication.class);
        when(authorization.requireIdentity(actor)).thenReturn(UUID.randomUUID().toString());
        when(authorization.hasRole(actor,"ESPECIALISTA")).thenReturn(true);
        var rights = mock(TrainingRightRepository.class);
        var generator = mock(TrainingPlanService.class);
        var service = new TrainingRights(rights,generator,null,null,authorization,new ObjectMapper());
        assertThrows(IllegalArgumentException.class, () -> service.submit(profile,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),actor));
        verifyNoInteractions(rights, generator);
    }
}
