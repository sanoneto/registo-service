package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingSessionObservationRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiPersonalizationControllerTest {
    @Test
    void onlyRegistersPreviewWithExplicitFlagInDevelopmentOrTests() {
        var runner = new ApplicationContextRunner().withUserConfiguration(AiPersonalizationController.class)
                .withBean(ControlledAiPersonalizationService.class, () -> mock(ControlledAiPersonalizationService.class))
                .withInitializer(ctx -> ctx.getBeanFactory().registerSingleton("trainingExecutionAuthorization", mock(TrainingExecutionAuthorization.class)))
                .withBean(TrainingHistoryService.class, () -> mock(TrainingHistoryService.class))
                .withBean(TrainingProgressionService.class, () -> mock(TrainingProgressionService.class));
        runner.withPropertyValues("spring.profiles.active=test").run(ctx ->
                assertTrue(ctx.getBeansOfType(AiPersonalizationController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=dev,prod", "training.ai-personalization.preview=true").run(ctx ->
                assertTrue(ctx.getBeansOfType(AiPersonalizationController.class).isEmpty()));
        runner.withPropertyValues("spring.profiles.active=dev", "training.ai-personalization.preview=true").run(ctx ->
                assertNotNull(ctx.getBean(AiPersonalizationController.class)));
    }

    @Test
    void pendingClinicalPlanNeverCallsAiAndPublishedPlanKeepsDeterministicDecisions() {
        var plans = mock(PlanoService.class);
        var storage = mock(PlanoDbStorage.class);
        var authorization = new TrainingExecutionAuthorization(plans, storage, new ClinicalEligibilityService());
        var history = new TrainingHistoryService(authorization, mock(ExerciseCatalogMetadataRepository.class),
                mock(TrainingSessionObservationRepository.class), new ObjectMapper().findAndRegisterModules());
        var ai = mock(ControlledAiPersonalizationService.class);
        var progression = mock(TrainingProgressionService.class);
        var controller = new AiPersonalizationController(ai, authorization, history, progression, true);
        UUID id = new UUID(0, 900);
        var actor = new UsernamePasswordAuthenticationToken("synthetic-specialist", null,
                AuthorityUtils.createAuthorityList("ROLE_ESPECIALISTA"));
        actor.setDetails(new VerifiedUsername(actor.getName()));
        var plan = PlanoResponseDTO.builder().nomeAluno(new UUID(0, 901).toString()).especialista(actor.getName())
                .contaAssociada(true).estadoPlano("ATIVO").estadoPedido("PENDENTE").link("synthetic-plan").build();
        var content = TrainingPlanResponse.builder().validationStatus("REVISTO_POR_PROFISSIONAL")
                .clinicalReview(new TrainingPlanResponse.ClinicalReview(actor.getName(), Instant.EPOCH, ClinicalEligibilityService.POLICY_VERSION))
                .build();
        when(plans.getByPlanoById(id)).thenReturn(plan);
        when(storage.loadForExecution("synthetic-plan")).thenReturn(Optional.of(content));
        when(storage.load("synthetic-plan")).thenReturn(Optional.of(content));
        var context = new Context("nasm_estabilizacao", new OptPhasePolicy.Readiness(OptPhasePolicy.Screening.CLEARED,
                Goal.GENERAL_FITNESS, Set.of(), Capacity.INDEPENDENT, List.of()), Level.LOW, Recovery.NORMAL, Set.of(),
                Set.of("PRIVATE_CLINICAL_TEXT"), List.of(new Availability(DayOfWeek.MONDAY, 20)), Set.of(), Set.of(), Map.of(), Set.of());
        var request = new AiPersonalizationController.Request(context, Style.CONCISE, true);
        assertThrows(AccessDeniedException.class, () -> controller.fromHistory(id, request, actor));
        verifyNoInteractions(ai, progression);

        plan.setEstadoPedido("FINALIZADO");
        assertThrows(AccessDeniedException.class, () -> controller.fromHistory(id, request, actor));
        verifyNoInteractions(ai, progression);
        plan.setClienteId(new UUID(0, 901));
        plan.setAprovadoEm(java.time.Instant.EPOCH);
        plan.setDisponivel(true);
        var result = new Result("VALIDATED_PREVIEW", null, Map.of(), Map.of(), Map.of(), List.of(), List.of());
        var trusted = new TrainingProgressionService.Preview(null, null, result, List.of(
                new TrainingProgressionService.Recommendation(new ProgressionPolicy.Decision("fixture", 7001,
                        ProgressionPolicy.Action.HOLD, "fixture", null, null, null), List.of())), false);
        when(progression.evaluate(id, context, actor)).thenReturn(new TrainingProgressionService.Evaluation(context, trusted));
        when(ai.personalize(context, result, Style.CONCISE, true, false)).thenReturn(
                new Outcome(State.NO_VALID_BASELINE, Reason.NO_VALID_BASELINE, result, List.of(), List.of(), Metrics.none()));
        var output = controller.fromHistory(id, request, actor);
        assertEquals(trusted, output.deterministic());
        assertTrue(output.backendGuidance().getFirst().contains("Mantém"));
        verify(ai).personalize(context, result, Style.CONCISE, true, false);
    }
}
