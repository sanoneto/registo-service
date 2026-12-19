package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingHistoryService;
import com.aneto.registo_horas_service.planos.service.TrainingProgressionService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TrainingHistoryActivationTest {
    @Test
    void developmentOrTestProfileAndExplicitFlagAreBothRequired() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TrainingHistoryController.class)
                .withBean(TrainingHistoryService.class, () -> mock(TrainingHistoryService.class))
                .withBean(TrainingProgressionService.class, () -> mock(TrainingProgressionService.class))
                .withInitializer(ctx -> ctx.getBeanFactory().registerSingleton("trainingExecutionAuthorization", mock(TrainingExecutionAuthorization.class)));
        runner.withPropertyValues("spring.profiles.active=dev").run(ctx ->
                assertTrue(ctx.getBeansOfType(TrainingHistoryController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=test,production", "training.progression.preview=true").run(ctx ->
                assertTrue(ctx.getBeansOfType(TrainingHistoryController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=test", "training.progression.preview=true").run(ctx ->
                assertNotNull(ctx.getBean(TrainingHistoryController.class)));
    }
}
