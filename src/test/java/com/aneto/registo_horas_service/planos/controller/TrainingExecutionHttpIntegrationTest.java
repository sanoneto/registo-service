package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.exception.GlobalExceptionHandler;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoStorage;
import com.aneto.registo_horas_service.planos.service.Impl.TrainingPlanServiceImpl;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import com.aneto.registo_horas_service.planos.modelos.TrainingValidator;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.repository.PlanoDadosRepository;
import com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO;
import static org.junit.jupiter.api.Assertions.*;
import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.Snapshot;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.GuideProgressRepository;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.security.GatewayAuthFilter;
import com.aneto.registo_horas_service.security.TrainingBearerTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class TrainingExecutionHttpIntegrationTest {
    private static final UUID PLAN = UUID.fromString("12345678-1111-2222-3333-012345678901");
    private static final String OWNER = "12345678-1111-2222-3333-012345678902";
    private static final String OTHER = "12345678-1111-2222-3333-012345678903";
    private static final String REVIEWER = "12345678-1111-2222-3333-012345678904";
    private static final String LINK = "contract-fixture";
    private static final String WORKOUT = "/api/v1/training/workout-session/" + PLAN;
    private static final String PROGRESS = "/api/v1/training/progress";
    private static final String SESSION = "{\"revision\":0,\"history\":{\"completed\":[]}}";
    private static final String LOG = "[{\"name\":\"Remada\",\"weight\":\"8\"}]";

    private final PlanoService plans = mock(PlanoService.class);
    private final TrainingPlanService training = mock(TrainingPlanService.class);
    private final PlanoDbStorage storage = mock(PlanoDbStorage.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ObjectMapper json = new ObjectMapper();
    private final com.aneto.registo_horas_service.planos.repository.PlanoRepository directory = mock(com.aneto.registo_horas_service.planos.repository.PlanoRepository.class);
    private final com.aneto.registo_horas_service.planos.service.TrainingRights rights=mock(com.aneto.registo_horas_service.planos.service.TrainingRights.class);
    private MockMvc mvc;

    @Test
    void commercialLimitsRequireVerifiedAdmin() throws Exception {
        var path="/api/v1/training/rights/"+OWNER+"/limits";
        for (String role:List.of("USER","ESPECIALISTA","ADMIN")) {
            mvc.perform(put(path).header("Authorization",bearer(OTHER,role))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"maxActive\":4,\"regenerations\":2}"))
                .andExpect(status().is(role.equals("ADMIN")?204:403));
        }
        verify(rights,only()).configure(UUID.fromString(OWNER),4,null,2);
    }

    @Test
    void clientSelection() throws Exception {
        var selected=UUID.fromString(REVIEWER);
        when(plans.eligibleSpecialist(selected)).thenReturn(true);
        when(rights.submit(any(),eq(UUID.fromString(OWNER)),isNull(),any(),any()))
                .thenReturn(PlanoResponseDTO.builder().id(PLAN.toString()).link("private").build());
        for(String choice:List.of(OTHER,REVIEWER,"")){
            var payload=new java.util.HashMap<String,String>();
            payload.put("studentName","fake");
            if(!choice.isEmpty())payload.put("requestedSpecialistId",choice);
            var result=mvc.perform(post("/api/v1/training/plan").header("Authorization",bearer(OWNER,"USER"))
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)));
            if(choice.equals(OTHER)) result.andExpect(status().isForbidden());
            else result.andExpect(status().isAccepted()).andExpect(content().json(
                    json.writeValueAsString(java.util.Map.of("id",PLAN,"requestAccepted",true)),true));
        }
        verify(rights).submit(argThat(p->selected.equals(p.getRequestedSpecialistId()) && p.getStudentName()==null),eq(UUID.fromString(OWNER)),isNull(),any(),any());
        verify(rights).submit(argThat(p->p.getRequestedSpecialistId()==null),eq(UUID.fromString(OWNER)),isNull(),any(),any());
    }

    @Test
    void exclusiveQueue() throws Exception {
        String url="/api/v1/planos/pedidos-gerais";
        String specialist=bearer(REVIEWER,"ESPECIALISTA");
        when(directory.eligibleSpecialist(UUID.fromString(REVIEWER))).thenReturn(true);
        when(directory.openRequests()).thenReturn(List.of(PLAN));
        for (String role:List.of("USER","ADMIN","ESPECIALISTA"))
            mvc.perform(get(url).header("Authorization",bearer(OTHER,role))).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization",specialist)).andExpect(status().isOk())
            .andExpect(content().json(json.writeValueAsString(java.util.Map.of("revision",0,"requests",List.of(PLAN))),true));
        var listener=mvc.perform(get(url+"/alteracoes?since=0").header("Authorization",specialist))
            .andExpect(request().asyncStarted()).andReturn();
        when(plans.claimOpenRequest(PLAN,UUID.fromString(REVIEWER))).thenReturn(true,false);
        for(int code:List.of(200,403))
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/planos/{id}/atualizar-status",PLAN)
                .header("Authorization",specialist).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("estadoPedido","A PROCESSAR")))).andExpect(status().is(code));
        listener.getAsyncResult(500);
    }
    private String secret;

    @BeforeEach
    void configureHttp() throws Exception {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        secret = java.util.HexFormat.of().formatHex(random);
        var authorization = new TrainingExecutionAuthorization(plans, storage, new ClinicalEligibilityService());
        var execution = new TrainingExecutionService(plans, training, authorization, sessions, mock(com.aneto.registo_horas_service.planos.service.TrainingHistoryService.class));
        var controller = new TrainingController(training, plans, mock(GuideProgressRepository.class), sessions,
                execution, authorization, rights);
        var principalFilter = new org.springframework.security.web.servletapi.SecurityContextHolderAwareRequestFilter();
        principalFilter.afterPropertiesSet();
        mvc = standaloneSetup(controller, new PlanoApprovalController(directory, authorization, training), new TrainingRightsController(rights,authorization), new PlanRequestController(directory, authorization, execution), new PlanoController(mock(com.aneto.registo_horas_service.planos.service.PlanLifecycleService.class), plans, execution, authorization))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new GatewayAuthFilter(TrainingBearerTestSupport.identity(secret)), principalFilter).build();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsForgedGatewayHeadersWithoutSignedCredentials() throws Exception {
        mvc.perform(put(WORKOUT).param("day", "A").contentType(MediaType.APPLICATION_JSON).content(SESSION)
                        .header("X-User-Id", OWNER).header("X-User-Roles", "ROLE_ADMIN"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).contentType(MediaType.APPLICATION_JSON).content(LOG)
                        .header("X-User-Id", OWNER).header("X-User-Roles", "ROLE_USER"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(sessions, training);
    }

    @Test
    void rejectsTamperedBearerEvenWithCorrectOwnerHeaders() throws Exception {
        String valid = bearer(OWNER, "USER");
        int signature = valid.lastIndexOf('.') + 1;
        String invalid = valid.substring(0, signature) + (valid.charAt(signature) == 'A' ? 'B' : 'A')
                + valid.substring(signature + 1);
        mvc.perform(put(WORKOUT).param("day", "A").contentType(MediaType.APPLICATION_JSON).content(SESSION)
                        .header("Authorization", invalid).header("X-User-Id", OWNER)
                        .header("X-User-Roles", "ROLE_USER"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(sessions, training);
    }

    @Test
    void signedUserCannotWriteAnotherOwnersPlanByOverridingHeaders() throws Exception {
        stored("FINALIZADO", prescription(true, true));
        mvc.perform(put(WORKOUT).param("day", "A").contentType(MediaType.APPLICATION_JSON).content(SESSION)
                        .header("Authorization", bearer(OTHER, "USER")).header("X-User-Id", OWNER)
                        .header("X-User-Roles", "ROLE_ADMIN"))
                .andExpect(status().isForbidden());
        mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).contentType(MediaType.APPLICATION_JSON).content(LOG)
                        .header("Authorization", bearer(OTHER, "USER")).header("X-User-Id", OWNER))
                .andExpect(status().isForbidden());
        verifyNoInteractions(sessions, training);
    }

    @Test
    void requiresReviewAndPublicationForBothWriteEndpoints() throws Exception {
        for (var entry : List.of(
                java.util.Map.entry("FINALIZADO", prescription(true, false)),
                java.util.Map.entry("PENDENTE", prescription(true, true)))) {
            stored(entry.getKey(), entry.getValue());
            mvc.perform(put(WORKOUT).param("day", "A").header("Authorization", bearer(OWNER, "USER"))
                            .contentType(MediaType.APPLICATION_JSON).content(SESSION))
                    .andExpect(status().isForbidden());
            mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).header("Authorization", bearer(OWNER, "USER"))
                            .contentType(MediaType.APPLICATION_JSON).content(LOG))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(sessions, training);
    }

    @Test
    void rejectsPendingNonClinicalExecution() throws Exception {
        stored("PENDENTE", prescription(false, false));
        mvc.perform(put(WORKOUT).param("day", "A").header("Authorization", bearer(OWNER, "USER"))
                .contentType(MediaType.APPLICATION_JSON).content(SESSION)).andExpect(status().isForbidden());
        mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).header("Authorization", bearer(OWNER, "USER"))
                .contentType(MediaType.APPLICATION_JSON).content(LOG)).andExpect(status().isForbidden());
        verifyNoInteractions(training, sessions);
    }

    @Test
    void requiresPlanForProgressAndExerciseToBelongToIt() throws Exception {
        stored("FINALIZADO", prescription(false, false));
        mvc.perform(post(PROGRESS).header("Authorization", bearer(OWNER, "USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(LOG))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).header("Authorization", bearer(OWNER, "USER"))
                        .contentType(MediaType.APPLICATION_JSON).content("[{\"name\":\"Outro\"}]"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(training);
    }

    @Test
    void acceptsReviewedPublishedClinicalPlanAndEligibleNonClinicalPlan() throws Exception {
        when(sessions.save(eq(OWNER), eq(PLAN), eq("A"), eq(0), anyString())).thenReturn(true);
        for (var entry : List.of(
                java.util.Map.entry("FINALIZADO", prescription(true, true)),
                java.util.Map.entry("FINALIZADO", prescription(false, false)))) {
            stored(entry.getKey(), entry.getValue());
            mvc.perform(put(WORKOUT).param("day", "A").header("Authorization", bearer(OWNER, "USER"))
                            .contentType(MediaType.APPLICATION_JSON).content(SESSION))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
            mvc.perform(post(PROGRESS).param("planId", PLAN.toString()).header("Authorization", bearer(OWNER, "USER"))
                            .header("X-User-Id", OTHER).contentType(MediaType.APPLICATION_JSON).content(LOG))
                    .andExpect(status().isOk());
        }
        verify(training, times(2)).saveProgressLogs(argThat(logs -> logs.size() == 1
                && "8".equals(logs.getFirst().getWeight())), eq(OWNER), eq(PLAN.toString()));
    }

    @Test
    void pendingClinicalPlanBlocksSessionWithoutDeletingHistory() throws Exception {
        stored("PENDENTE", prescription(true, false));
        when(sessions.find(OWNER, PLAN, "A")).thenReturn(Optional.of(new Snapshot(2, "{\"completed\":[]}")));
        mvc.perform(get(WORKOUT).param("day", "A").header("Authorization", bearer(OWNER, "USER")))
                .andExpect(status().isForbidden());
        verify(sessions, never()).find(any(),any(),any());
        verifyNoInteractions(training);
        verify(sessions, never()).save(any(), any(), any(), anyInt(), any());
    }

    @Test
    void reactivationDoesNotPublishAClinicalPlanWithoutReview() throws Exception {
        stored("PENDENTE", prescription(true, false));
        mvc.perform(post("/api/v1/planos/{id}/reativar", PLAN).header("Authorization", bearer(REVIEWER, "ESPECIALISTA")))
                .andExpect(status().isForbidden());
        verify(plans, never()).reativarPlanoAposPagamento(any(), anyInt());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"/api/planos", "/api/v1/planos"})
    void privatePlanDetailUsesCurrentOwnershipAndAssignment(String prefix) throws Exception {
        var row = PlanoResponseDTO.builder().id(PLAN.toString()).nomeAluno(OWNER).especialista(REVIEWER)
                .link(LINK).contaAssociada(true).estadoPlano("ATIVO").estadoPedido("PENDENTE").build();
        when(plans.getByPlanoById(PLAN)).thenReturn(row);
        String url = prefix + "/" + PLAN;

        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("Authorization", bearer(OWNER, "USER", -120))).andExpect(status().isUnauthorized());

        for (String state : List.of("PENDENTE", "FINALIZADO")) {
            row.setEstadoPedido(state);
            row.setClienteId(UUID.fromString(OWNER));
            row.setDisponivel(false);
            mvc.perform(get(url).header("Authorization", bearer(OWNER,"USER"))).andExpect(status().isForbidden());
            row.setDisponivel("FINALIZADO".equals(state));
            if (row.isDisponivel()) mvc.perform(get(url).header("Authorization", bearer(OWNER,"USER"))).andExpect(status().isOk());
            for (String token : List.of(bearer(REVIEWER, "ESPECIALISTA"))) {
                mvc.perform(get(url).header("Authorization", token))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.estadoPedido").value(state));
            }
            for (String role : List.of("USER", "ESPECIALISTA")) {
                mvc.perform(get(url).header("Authorization", bearer(OTHER, role)))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Acesso negado: Não tem permissões para esta ação."))
                        .andExpect(jsonPath("$.nomeAluno").doesNotExist()).andExpect(jsonPath("$.link").doesNotExist());
            }
        }

        row.setNomeAluno(OTHER);
        row.setClienteId(UUID.fromString(OTHER));
        row.setDisponivel(false);
        row.setEspecialista(null);
        mvc.perform(get(url).header("Authorization", bearer(OWNER, "USER"))).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization", bearer(REVIEWER, "ESPECIALISTA"))).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization", bearer(OTHER, "USER"))).andExpect(status().isForbidden());
        when(plans.getByPlanoById(PLAN)).thenThrow(new java.util.NoSuchElementException("fixture"));
        mvc.perform(get(url).header("Authorization", bearer(OTHER, "USER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Acesso negado: Não tem permissões para esta ação."));
    }

    @org.junit.jupiter.api.Test
    void personalSessionIsSeparateFromSpecialistObservation() throws Exception {
        var data = prescription(false,false);
        stored("FINALIZADO",data);
        when(training.getStatusDoPlano(PLAN.toString())).thenReturn(
            com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse.builder().plano(data).build());
        var url="/api/v1/training/plan/"+PLAN+"/status";
        var observer=bearer(REVIEWER,"ESPECIALISTA");
        mvc.perform(get(url).header("Authorization",observer)).andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.plano.personalSessionEligible").value(false));
        mvc.perform(get(WORKOUT).param("day","A").header("Authorization",observer)).andExpect(status().isForbidden());
        mvc.perform(get(url).header("Authorization",bearer(OWNER,"USER"))).andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.plano.personalSessionEligible").value(true));
    }

    @Test
    void historicalApproval() throws Exception {
        json.findAndRegisterModules();
        var legacy=json.readValue("""
                {"plan":[{"day":"A","exercises":[{"rpe":"5","name":"Synthetic squat 479888753","reps":"12","rest":"60s","sets":"1","tempo":"4-2-1","exerciseId":479888753}]}],
                "userProfile":{"age":40,"heightCm":173,"protocol":"nasm_estabilizacao","weightKg":70,"objective":"Saúde","exerciseHistory":"beginner_0_6m","frequencyPerWeek":1,
                "clinicalScreening":{"knownCondition":false,"activeRegularly":true,"concerningSymptoms":false,"functionalCapacity":"INDEPENDENT"},"durationPerSession":"20 min"},"reviewRequiredForEdits":true}
                """, TrainingPlanResponse.class);
        stored("FINALIZADO",legacy);
        when(directory.clientName(UUID.fromString(OWNER))).thenReturn(Optional.of("Synthetic"));
        mvc.perform(post("/api/v1/training/plan/{id}/aprovar",PLAN).param("clienteId",OWNER)
                        .header("Authorization",bearer(REVIEWER,"ESPECIALISTA")))
                .andExpect(status().isForbidden());
        var repo=mock(PlanoDadosRepository.class);

        var data=(com.fasterxml.jackson.databind.node.ObjectNode)json.valueToTree(legacy);
        data.put("legacyExtra", "unchanged");
        var row=new PlanoDados(LINK,data,null,OWNER);
        when(repo.findForExecution(LINK)).thenReturn(Optional.of(row));
        var db=new PlanoDbStorage(repo,json);
        var source=mock(PlanoStorage.class);
        when(source.load(LINK)).thenReturn(Optional.of(legacy));
        doAnswer(call -> {
            db.recordHistoricalReview(LINK,call.getArgument(1));
            return null;
        }).when(source).recordHistoricalReview(eq(LINK),any());
        var catalog=mock(ExerciseVideoService.class);
        when(catalog.getCatalogItem(479888753L)).thenReturn(Optional.of(new ExerciseCatalogItemDTO(
                "Synthetic squat 479888753","Legs",null,null,null,479888753L)));
        var service=new TrainingPlanServiceImpl(plans,null,null,null,null,new ClinicalEligibilityService(),
                new TrainingValidator(catalog),catalog,source,null,null);
        var request=json.treeToValue(json.valueToTree(legacy),TrainingPlanResponse.class);
        service.publishReviewedPlan(request,REVIEWER,PLAN.toString());
        assertEquals(data.get("plan"),row.getDados().get("plan"));
        assertEquals("unchanged",row.getDados().get("legacyExtra").asText());
        assertEquals(OWNER,row.getUsername());
        verify(plans,never()).markReviewedRevisionPending(PLAN);
        when(sessions.save(eq(OWNER), eq(PLAN), eq("A"), eq(0), anyString())).thenReturn(true);
        var reviewed=db.loadForExecution(LINK).orElseThrow();
        stored("FINALIZADO",reviewed);
        var entity=new Plano();
        when(directory.findForUpdate(PLAN)).thenReturn(Optional.of(entity));
        mvc.perform(post("/api/v1/training/plan/{id}/aprovar",PLAN).param("clienteId",OWNER)
                        .header("Authorization",bearer(REVIEWER,"ESPECIALISTA")))
                .andExpect(status().isNoContent());
        assertEquals(UUID.fromString(REVIEWER),entity.getAprovadoPor());
        assertNotNull(entity.getAprovadoEm());
        SecurityContextHolder.clearContext();
        mvc.perform(put(WORKOUT).param("day","A").contentType(MediaType.APPLICATION_JSON).content(SESSION).header("Authorization",bearer(OWNER,"USER"))).andExpect(status().isOk());
        plans.getByPlanoById(PLAN).setDataFim("2000-01-01");
        mvc.perform(put(WORKOUT).param("day","A").contentType(MediaType.APPLICATION_JSON).content(SESSION).header("Authorization",bearer(OWNER,"USER"))).andExpect(status().isForbidden());
    }

    private void stored(String status, TrainingPlanResponse prescription) {
        var row = PlanoResponseDTO.builder().id(PLAN.toString()).nomeAluno(OWNER).especialista(REVIEWER)
                .link(LINK).contaAssociada(true).estadoPlano("ATIVO").estadoPedido(status).clienteId(UUID.fromString(OWNER)).disponivel("FINALIZADO".equals(status)).build();
        when(plans.lockPlanForUpdate(PLAN)).thenReturn(row);
        when(plans.getByPlanoById(PLAN)).thenReturn(row);
        when(storage.loadForExecution(LINK)).thenReturn(Optional.of(prescription));
    }

    private TrainingPlanResponse prescription(boolean clinical, boolean reviewed) {
        var day = new TrainingDay("A", List.of(TrainingExercise.builder().name("Remada").build()));
        return TrainingPlanResponse.builder().plan(List.of(day)).reviewRequiredForEdits(clinical)
                .userProfile(UserProfileRequest.builder().age(30).exerciseHistory("sedentary")
                        .clinicalScreening(new ClinicalScreening(false, false, false, INDEPENDENT)).build())
                .clinicalReview(reviewed ? new TrainingPlanResponse.ClinicalReview(
                        REVIEWER, Instant.now().minusSeconds(1), ClinicalEligibilityService.POLICY_VERSION) : null)
                .validationStatus(reviewed ? "REVISTO_POR_PROFISSIONAL" : "VALIDACAO_TECNICA").build();
    }

    private String bearer(String actor, String role) {
        return bearer(actor, role, 120);
    }

    private String bearer(String actor, String role, long seconds) {
        return "Bearer " + Jwts.builder().setSubject("fixture").claim("userPublicId", actor)
                .claim("roles", List.of(role)).setExpiration(Date.from(Instant.now().plusSeconds(seconds)))
                .signWith(new SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"),
                        SignatureAlgorithm.HS256).compact();
    }
}
