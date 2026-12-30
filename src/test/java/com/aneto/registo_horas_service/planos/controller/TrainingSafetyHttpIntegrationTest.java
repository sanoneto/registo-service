package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.mapper.ExerciseHistoryMapper;
import com.aneto.registo_horas_service.planos.modelos.Training;
import com.aneto.registo_horas_service.planos.modelos.TrainingValidator;
import com.aneto.registo_horas_service.planos.repository.ExerciseHistoryRepository;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.aneto.registo_horas_service.planos.repository.GuideProgressRepository;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class TrainingSafetyHttpIntegrationTest {
    private static final UUID ID = UUID.fromString("12345678-1111-2222-3333-012345678901");
    private static final String OWNER = "12345678-1111-2222-3333-012345678902";
    private static final String LINK = "planos/aluno/plan/legacy.json";
    private final ObjectMapper json = new ObjectMapper();
    private final PlanoService plans = mock(PlanoService.class);
    private final PlanoStorage storage = mock(PlanoStorage.class);
    private final Training ai = mock(Training.class);
    private final TrainingGenerationAsyncService async = mock(TrainingGenerationAsyncService.class);
    private final PlanoRegistoHelper helper = mock(PlanoRegistoHelper.class);
    private MockMvc mvc;
    private final TrainingRightRepository rights = mock(TrainingRightRepository.class);
    private TrainingPlanServiceImpl service;

    @BeforeEach
    void configureHttpAndRealPolicies() {
        var catalog = mock(ExerciseVideoService.class);
        when(catalog.getExerciseDictionary()).thenReturn(Map.of("PERNAS", List.of("Agachamento assistido")));
        service = new TrainingPlanServiceImpl(plans, mock(ExerciseHistoryMapper.class),
                mock(ExerciseHistoryRepository.class), ai, new ProfileValidationService(),
                new ClinicalEligibilityService(), new TrainingValidator(catalog), catalog, storage,
                helper, async);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "legacyGuide",
                new com.aneto.registo_horas_service.planos.service.LegacySessionGuide(
                        mock(WorkoutSessionRepository.class), json, false));
        var authorization = new TrainingExecutionAuthorization(plans, mock(PlanoDbStorage.class), new ClinicalEligibilityService());
        var controller = new TrainingController(service, plans, mock(GuideProgressRepository.class),
                mock(WorkoutSessionRepository.class),
                new TrainingExecutionService(plans, service, authorization, mock(WorkoutSessionRepository.class), mock(com.aneto.registo_horas_service.planos.service.TrainingHistoryService.class)), authorization, new TrainingRights(rights, service, plans, helper, authorization, json));
        mvc = standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
        when(plans.getByPlanoById(ID)).thenReturn(PlanoResponseDTO.builder().id(ID.toString())
                .clienteId(java.util.UUID.fromString(OWNER)).disponivel(true).nomeAluno(OWNER).especialista("revisor").contaAssociada(true).link(LINK).build());
        var locked = plans.getByPlanoById(ID);
        when(plans.lockPlanForUpdate(ID)).thenReturn(locked);
        authenticate(OWNER, "ROLE_USER");
    }

    @Test
    void explicitAssociationDoesNotGrantGeneralPrescriptionRights() {
        var coach=UUID.randomUUID();
        var client=UUID.randomUUID();
        authenticate(coach.toString(),"ROLE_ESPECIALISTA");
        var dto=plans.getByPlanoById(ID);
        dto.setEspecialista(coach.toString());
        dto.setEstadoPlano("ATIVO");
        dto.setEstadoPedido("FINALIZADO");
        when(plans.eligibleSpecialist(coach)).thenReturn(true);
        var content=TrainingPlanResponse.builder().userProfile(profile()).build();
        when(storage.load(LINK)).thenReturn(Optional.of(content));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.security.access.AccessDeniedException.class,
                ()->service.associateConfirmed(ID,client));
        when(plans.eligibleAssociationClient(client)).thenReturn(true);
        service.associateConfirmed(ID,client);
        org.junit.jupiter.api.Assertions.assertEquals(client.toString(),content.getUserProfile().getStudentUsername());
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.security.access.AccessDeniedException.class,
                ()->service.associarPlanoAConta(ID.toString(),client.toString()));
    }

    @Test
    void correctedAccountRequiresNewClinicalReviewAndPreservesExercises() {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        var target = UUID.randomUUID().toString();
        var dto = plans.getByPlanoById(ID);
        dto.setEstadoPlano("ATIVO");
        dto.setEstadoPedido("FINALIZADO");
        var exercise = TrainingExercise.builder().name("Remada").build();
        var content = TrainingPlanResponse.builder().userProfile(profile())
                .plan(List.of(new TrainingDay("A",List.of(exercise))))
                .clinicalReview(new TrainingPlanResponse.ClinicalReview("revisor", java.time.Instant.EPOCH,
                        ClinicalEligibilityService.POLICY_VERSION)).build();
        when(storage.load(LINK)).thenReturn(Optional.of(content));
        when(plans.canPrescribeFor(target,"revisor")).thenReturn(true);
        service.associarPlanoAConta(ID.toString(),target);
        org.junit.jupiter.api.Assertions.assertNull(content.getClinicalReview());
        org.junit.jupiter.api.Assertions.assertEquals(target,content.getUserProfile().getStudentUsername());
        org.junit.jupiter.api.Assertions.assertSame(exercise,content.getPlan().getFirst().getExercises().getFirst());
        verify(plans).updatePlano(eq(ID.toString()),argThat(request ->
                request.getEstadoPedido()==com.aneto.registo_horas_service.planos.enums.EstadoPedido.PENDENTE));
        verify(storage).save(LINK,content);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void invalidGenerationReturnsBadRequestInsteadOfReadingAnExistingPlan() throws Exception {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        mvc.perform(post("/api/v1/training/plan").param("id", ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(storage, async, ai);
    }

    @Test
    void declaredLimitationReturnsReviewRequiredBeforeDispatch() throws Exception {
        var actor = UUID.fromString("12345678-1111-4222-8333-012345678903");
        var client = UUID.fromString(OWNER);
        var command = UUID.randomUUID();
        authenticate(actor.toString(), "ROLE_ESPECIALISTA");
        var current = plans.getByPlanoById(ID);
        current.setEspecialista(actor.toString());
        current.setEstadoPedido("PENDENTE");
        var balance = mock(TrainingRightRepository.Balance.class);
        when(balance.getPlanId()).thenReturn(ID);
        when(balance.getRemaining()).thenReturn(1);
        when(rights.start(eq(actor), eq(command), eq(client), anyString())).thenReturn(1);
        when(rights.archive(client, ID, actor, command)).thenReturn(1);
        when(rights.balances(client)).thenReturn(List.of(balance));
        when(rights.debit(client, ID)).thenReturn(1);
        var profile = profile();
        profile.setPathology("Lesão no joelho");
        mvc.perform(post("/api/v1/training/plan").param("id", ID.toString())
                        .header("Idempotency-Key", command.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(profile)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CLINICAL_REVIEW_REQUIRED"));
        verifyNoInteractions(storage, async, ai);
    }

    @Test
    void repeatedGenerationDoesNotAdvanceTheCycleOrTriggerDeload() throws Exception {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        var fixture = plans.getByPlanoById(ID);
        fixture.setContaAssociada(false);
        fixture.setClienteId(null);
        fixture.setAlunoTempId(ID.toString());
        var current = plans.getByPlanoById(ID);
        current.setSemanaCiclo(3);
        current.setDataUpdate(java.time.LocalDate.now().toString());
        var profile = profile();
        profile.setStudentUsername(null);
        when(plans.findAtivoAndConcluidoByAlunoTempId(ID.toString())).thenReturn(Optional.of(current));
        when(helper.upsert(anyString(), any(), anyString(), eq(ID.toString()), eq(3), eq(false),
                any(), isNull(), eq("revisor"))).thenReturn(current);
        for (int repeat = 0; repeat < 2; repeat++) {
            mvc.perform(post("/api/v1/training/plan").param("id", ID.toString())
                            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(profile)))
                    .andExpect(status().isAccepted());
        }
        verify(async, times(2)).gerarEGuardarPlano(any(), eq("revisor"), eq(ID.toString()), anyString(),
                eq(3), eq(false), anyList(), eq("revisor"));
    }

    @Test
    void readsLegacyPlanWithoutApplyingNewProfileRequirements() throws Exception {
        when(storage.load(LINK)).thenReturn(Optional.of(
                TrainingPlanResponse.builder().summary("Plano legado").build()));
        mvc.perform(post("/api/v1/training/plan").param("id", ID.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary").value("Plano legado"));
        verifyNoInteractions(async, ai);
    }

    @Test
    void replacingWithAnExerciseOutsideCatalogDoesNotWrite() throws Exception {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        when(storage.load(LINK)).thenReturn(Optional.of(plan("Agachamento assistido")));
        mvc.perform(put("/api/v1/training/plan").param("id", ID.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(plan("Fora do catálogo"))))
                .andExpect(status().isBadRequest());
        verify(storage, never()).save(anyString(), any());
    }

    @Test
    void rejectsIntensityOutsideTheProfilesLimitOnEdit() throws Exception {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        when(storage.load(LINK)).thenReturn(Optional.of(plan("Agachamento assistido")));
        var submitted = plan("Agachamento assistido");
        submitted.getPlan().getFirst().getExercises().getFirst().setRpe("8–9");
        mvc.perform(put("/api/v1/training/plan").param("id", ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(submitted)))
                .andExpect(status().isBadRequest());
        verify(storage, never()).save(anyString(), any());
    }

    @Test
    void assignedSpecialistCannotForgeReviewThroughOrdinaryEdit() throws Exception {
        authenticate("revisor", "ROLE_ESPECIALISTA");
        when(storage.load(LINK)).thenReturn(Optional.of(plan("Agachamento assistido")));
        var submitted = plan("Agachamento assistido");
        submitted.setValidationStatus("APROVADO");
        submitted.setPrimaryDiagnosis("Inventado");
        mvc.perform(put("/api/v1/training/plan").param("id", ID.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(submitted)))
                .andExpect(status().isOk());
        verify(storage).save(eq(LINK), argThat(saved -> saved.getPrimaryDiagnosis() == null
                && saved.getClinicalReview() == null && "VALIDACAO_TECNICA".equals(saved.getValidationStatus())));
    }

    @Test
    void onlyAssignedSpecialistCanPublishClinicalReview() throws Exception {
        var auth = authenticate("outro", "ROLE_ESPECIALISTA");
        var review = put("/api/v1/training/plan/{id}/clinical-review", ID)
                .principal(auth).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(plan("Agachamento assistido")));
        mvc.perform(review).andExpect(status().isForbidden());

        var stored = plan("Agachamento assistido");
        stored.getUserProfile().setPathology("Limitação declarada");
        when(storage.load(LINK)).thenReturn(Optional.of(stored));
        mvc.perform(put("/api/v1/training/plan/{id}/clinical-review", ID)
                        .principal(authenticate("revisor", "ROLE_ESPECIALISTA"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(plan("Agachamento assistido"))))
                .andExpect(status().isNoContent());
        verify(storage).save(eq(LINK), argThat(saved -> "revisor".equals(saved.getClinicalReview().reviewer())));
        verify(plans).markReviewedRevisionPending(ID);
        verifyNoInteractions(ai);
    }

    private UsernamePasswordAuthenticationToken authenticate(String name, String role) {
        var authentication = new UsernamePasswordAuthenticationToken(name, "", AuthorityUtils.createAuthorityList(role));
        authentication.setDetails(new com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername(name));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return authentication;
    }

    @Test
    void approvedClientOtherSpecialistAndAdminCannotEditOrRegenerate() throws Exception {
        for (String role : List.of("ROLE_USER", "ROLE_ESPECIALISTA", "ROLE_ADMIN")) {
            authenticate(role.equals("ROLE_USER") ? OWNER : "outro",role);
            mvc.perform(put("/api/v1/training/plan").param("id",ID.toString())
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(plan("Teste"))))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/training/plan").param("id",ID.toString())
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(profile())))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(storage, async, ai);
    }

    @Test
    void classicReviewCannotReplacePersonalizedDistribution() {
        var proposal = plan("Agachamento assistido");
        proposal.getUserProfile().setWeeklyPreferences(
                new com.aneto.registo_horas_service.planos.dto.request.WeeklyPreferences(List.of(List.of("CORE")), null));
        var error = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.createReviewedPlan(proposal, "revisor"));
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("distribuição semanal personalizada"));
        verifyNoInteractions(storage, async, ai);
    }

    private UserProfileRequest profile() {
        return UserProfileRequest.builder().studentUsername(OWNER).age(30).weightKg(70.0).heightCm(170.0).objective("Saúde")
                .frequencyPerWeek(1).exerciseHistory("sedentary").durationPerSession("30 min")
                .clinicalScreening(new ClinicalScreening(false, false, false, INDEPENDENT)).build();
    }

    private TrainingPlanResponse plan(String exercise) {
        return TrainingPlanResponse.builder().userProfile(profile()).plan(List.of(new TrainingDay("A",
                List.of(TrainingExercise.builder().name(exercise).sets("2").reps("12").rpe("5").build())))).build();
    }
}
