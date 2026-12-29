package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.dto.*;
import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.ExerciseHistoryResponse;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.mapper.ExerciseHistoryMapper;
import com.aneto.registo_horas_service.planos.modelos.Training;
import com.aneto.registo_horas_service.planos.repository.ExerciseHistoryRepository;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService;
import com.aneto.registo_horas_service.planos.service.TrainingPlanService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TrainingPlanServiceImpl implements TrainingPlanService {

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private static final String SEM_ESPECIALISTA = "Sem Especialista";
    private static final String FOCO_PADRAO = "Reabilitação";
    private static final String SERIES_PADRAO = "3";
    private static final String REPS_PADRAO = "10-12";

    private final PlanoService planoService;
    private final ExerciseHistoryMapper exerciseHistoryMapper;
    private final ExerciseHistoryRepository exerciseHistoryRepository;
    private final Training training;
    private final com.aneto.registo_horas_service.planos.service.ProfileValidationService profileValidation;
    private final com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService clinicalEligibility;
    private final com.aneto.registo_horas_service.planos.modelos.TrainingValidator trainingValidator;
    private final com.aneto.registo_horas_service.planos.service.ExerciseVideoService exerciseCatalog;

    // Leitura: S3 primeiro, BD como fallback. Escrita: BD + S3 (ver PlanoStorage)
    private final PlanoStorage planoStorage;
    private final PlanoRegistoHelper planoRegistoHelper;
    private final TrainingGenerationAsyncService trainingGenerationAsyncService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.aneto.registo_horas_service.planos.service.LegacySessionGuide legacyGuide;

    private TrainingPlanResponse guidedView(TrainingPlanResponse data, String id) {
        var actor = currentActor();
        return legacyGuide.view(data, id, actor != null && actor.isAuthenticated() ? actor.getName() : null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private Optional<com.aneto.registo_horas_service.planos.service.PrescriptionGeneration> prescriptionGeneration = Optional.empty();

    @Value("${training.prescription.v1-only:false}")
    private boolean v1Only;
    @Value("${training.prescription.commercial:false}")
    private boolean commercial;

    // Só serve para formar o prefixo do "link" do plano. Com valor por omissão,
    // a configuração do S3 pode ser removida sem partir o arranque.
    @Value("${spring.cloud.aws.s3.folder-name:planos/}")
    private String s3Folder;

    /** Dados necessários para gerar um novo plano (partilhados entre geração síncrona e assíncrona). */
    private record ContextoGeracao(List<String> exerciciosParaEvitar, int semanaCiclo, boolean deload) {
    }

    // =========================================================================
    // Leitura / geração
    // =========================================================================

    @Override
    public TrainingPlanResponse getOrGeneratePlan(UserProfileRequest request, String username, String planId) {
        long inicio = System.currentTimeMillis();
        String key = buscarChaveDoPlano(planId, username, request);

        // 1. Modo consulta (pedido sem dados suficientes): leitura direta, S3 com fallback para a BD
        if (request == null) {
            Optional<TrainingPlanResponse> loaded = loadFromS3(key);
            if (loaded.isEmpty()) {
                log.warn("[getOrGeneratePlan] Plano não encontrado (S3 nem BD) para a chave '{}'.", key);
            }
            return loaded.map(data -> guidedView(data, planId)).orElse(null);
        }

        if ((commercial || v1Only || request != null && (request.getPrescriptionIntake() != null || request.getRoutine()!=null)) && prescriptionGeneration.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "V1_GENERATOR_UNAVAILABLE");
        validatePhase(request, username);
        clinicalEligibility.requireAutomaticEligibility(request, prescriptionGeneration.isPresent());

        if (prescriptionGeneration.isPresent()) {
            return prescriptionGeneration.get().generate(request, username, key, planId, currentActor(), false);
        }

        // 2. Geração síncrona com IA
        ContextoGeracao ctx = prepararContextoGeracao(request, username);

        TrainingPlanResponse newPlan = training.generateTrainingPlan(
                request, ctx.exerciciosParaEvitar(), ctx.semanaCiclo());

        sincronizarBlocosComPlanoClassico(newPlan);
        configurarNovoPlano(newPlan, request);
        salvarDadosDoPlano(username, request, key, newPlan, planId, false, ctx.semanaCiclo(), ctx.deload());

        log.info("[getOrGeneratePlan] Plano gerado e guardado em {} ms", System.currentTimeMillis() - inicio);
        return newPlan;
    }

    @Override
    @Transactional
    public PlanoResponseDTO submitRequest(UserProfileRequest profile, String client) {
        profileValidation.validateRequest(profile, true);
        var screening = profile.getClinicalScreening();
        if (screening == null || screening.activeRegularly() == null || screening.concerningSymptoms() == null
                || screening.knownCondition() == null || screening.functionalCapacity() == null) {
            throw new IllegalArgumentException("Complete a triagem clínica.");
        }
        var intake = profile.getPrescriptionIntake();
        if (profile.privateRecipient() || (intake != null && (intake.initialAssessment() != null
                || (intake.observedPowerRevisions() != null && !intake.observedPowerRevisions().isEmpty())
                || (intake.professionallyObservedPreparation() != null && !intake.professionallyObservedPreparation().isEmpty())))) {
            throw new org.springframework.security.access.AccessDeniedException("A avaliação é reservada ao especialista.");
        }
        // O pedido contém só o questionário. A prescrição e a revisão são atos profissionais distintos.
        profile.setStudentUsername(client);
        profile.setProtocol(null);
        String key = gerarCaminhoPadrao(client);
        var receipt = planoRegistoHelper.upsert(client, profile, key, null, 1, false, EstadoPedido.PENDENTE, null, null);
        if (!UUID.fromString(client).equals(receipt.getClienteId())) {
            throw new org.springframework.security.access.AccessDeniedException("Conta não confirmada.");
        }
        planoStorage.save(key, TrainingPlanResponse.builder().userProfile(profile).plan(java.util.List.of())
                .reviewRequiredForEdits(true).validationStatus("AGUARDA_REVISAO").build());
        return receipt;
    }

    @Override
    public PlanoResponseDTO iniciarGeracaoAssincrona(UserProfileRequest request, String username, String planId, String specialist) {
        if ((commercial || v1Only || request != null && (request.getPrescriptionIntake() != null || request.getRoutine()!=null)) && prescriptionGeneration.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "V1_GENERATOR_UNAVAILABLE");
        validatePhase(request, username);
        clinicalEligibility.requireAutomaticEligibility(request, prescriptionGeneration.isPresent());

        String key = buscarChaveDoPlano(planId, username, request);
        if (prescriptionGeneration.isPresent()) {
            var actor = currentActor();
            var reservation = prescriptionGeneration.get().reserve(request, username, key, planId, actor);
            trainingGenerationAsyncService.gerarPrescricao(request, username, reservation.getId(),
                    reservation.getLink(), actor, isBlank(planId));
            return reservation;
        }
        ContextoGeracao ctx = prepararContextoGeracao(request, username);

        PlanoResponseDTO planoRegistado = planoRegistoHelper.upsert(username, request, key, planId,
                ctx.semanaCiclo(), ctx.deload(), EstadoPedido.A_PROCESSAR, null, specialist);

        trainingGenerationAsyncService.gerarEGuardarPlano(
                request, username, planoRegistado.getId(), key,
                ctx.semanaCiclo(), ctx.deload(), ctx.exerciciosParaEvitar(), specialist);

        return planoRegistado;
    }

    @Override
    public PlanoStatusResponse getStatusDoPlano(String planId) {
        PlanoResponseDTO plano = buscarPlanoPorId(planId).orElse(null);
        if (plano == null) return null;

        PlanoStatusResponse.PlanoStatusResponseBuilder builder = PlanoStatusResponse.builder()
                .planId(plano.getId())
                .estadoPedido(plano.getEstadoPedido())
                .erroMensagem(plano.getErroMensagem());

        // O plano pode ser carregado se estiver FINALIZADO ou PENDENTE.
        // loadFromS3 já sincroniza os blocos com a estrutura legada.
        if ((planoDisponivelParaLeitura(plano.getEstadoPedido()) || EstadoPedido.FECHADO.name().equals(plano.getEstadoPedido())) && isLinkValido(plano.getLink())) {
            loadFromS3(plano.getLink()).ifPresent(data -> {
                enrichHistoricalIds(data);
                builder.plano(guidedView(data, planId));
            });
        }

        return builder.build();
    }

    private void enrichHistoricalIds(TrainingPlanResponse data) {
        // Enrich the response only. Never regenerate or save a historical prescription.
        if (data.getDeterministicPrescription() == null && data.getPlan() != null) {
            var catalogue = exerciseCatalog.getExerciseCatalog();
            for (var day : data.getPlan()) {
                if (day == null || day.getExercises() == null) continue;
                for (var ex : day.getExercises()) {
                    if (ex == null || ex.getExerciseId() != null || ex.getName() == null
                            || ex.getVideoUrl() == null) continue;
                    String ref = ExerciseVideoMapper.key(ex.getVideoUrl());
                    if(ref.isEmpty()) continue;
                    var matches = catalogue.stream()
                            .filter(c -> ex.getName().trim().equalsIgnoreCase(c.name()))
                            .filter(c -> ref.equals(ExerciseVideoMapper.key(c.videoUrl())))
                            .toList();
                    if (matches.size() == 1 && matches.get(0).videoState() ==
                            com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State.CONTENT_VERIFIED) {
                        ex.setExerciseId(matches.get(0).id());
                    }
                }
            }
        }
    }

    private ContextoGeracao prepararContextoGeracao(UserProfileRequest request, String username) {
        Optional<PlanoResponseDTO> planoAnterior = isAlunoSemConta(request)
                ? planoService.findAtivoAndConcluidoByAlunoTempId(request.getAlunoTempId())
                : planoService.findAtivoAndConcluidoByUsername(username);

        int semanaCiclo = planoAnterior.map(plan -> Math.max(1, plan.getSemanaCiclo())).orElse(1);
        return new ContextoGeracao(
                carregarExerciciosParaEvitar(planoAnterior),
                semanaCiclo,
                false);
    }

    private boolean planoDisponivelParaLeitura(String estadoPedido) {
        return EstadoPedido.FINALIZADO.getDescricao().equalsIgnoreCase(estadoPedido)
                || EstadoPedido.PENDENTE.getDescricao().equalsIgnoreCase(estadoPedido);
    }

    // =========================================================================
    // Conversão clinicalPlan/blocks -> plan (legado)
    // =========================================================================

    /**
     * Mapeia a lista 'clinicalPlan' (multi-dias) para a estrutura 'plan' legada,
     * garantindo que a resposta ao Frontend nunca vá vazia.
     */
    private void sincronizarBlocosComPlanoClassico(TrainingPlanResponse plan) {
        if (plan == null || !nullSafe(plan.getPlan()).isEmpty()) return; // já tem exercícios válidos
        if (nullSafe(plan.getClinicalPlan()).isEmpty()) return;

        plan.setPlan(plan.getClinicalPlan().stream()
                .map(this::converterDia)
                .collect(Collectors.toCollection(ArrayList::new)));
    }

    private TrainingDay converterDia(ClinicalDay clinicalDay) {
        TrainingDay day = new TrainingDay();
        day.setDay(clinicalDay.getDay());
        day.setExercises(clinicalDay.getExercises());
        return day;
    }


    private List<String> carregarExerciciosParaEvitar(Optional<PlanoResponseDTO> planoAnterior) {
        return planoAnterior
                .filter(p -> isLinkValido(p.getLink()))
                .flatMap(p -> loadFromS3(p.getLink())) // já sincroniza com a estrutura legada
                .map(antigo -> nullSafe(antigo.getPlan()).stream()
                        .flatMap(day -> nullSafe(day.getExercises()).stream())
                        .map(TrainingExercise::getName)
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.toCollection(ArrayList::new)))
                .orElseGet(ArrayList::new);
    }

    // =========================================================================
    // Atualização / associação
    // =========================================================================

    @Override
    @Transactional
    public void updatePlan(TrainingPlanResponse newPlan, String username, String planId) {
        saveValidatedEdit(newPlan, planId, null);
    }

    @Override
    public PlanoResponseDTO createReviewedPlan(TrainingPlanResponse plan, String reviewer) {
        UserProfileRequest profile = plan.getUserProfile();
        profileValidation.validate(profile);
        String student = profile.getStudentUsername();
        if (isBlank(student) && isBlank(profile.getStudentName())) {
            throw new IllegalArgumentException("Identifique o praticante.");
        }
        profile.setAlunoTempId(isBlank(student) ? UUID.randomUUID().toString() : null);
        String username = isBlank(student) ? reviewer : student;
        if (plan.getDietPlan() != null) throw new IllegalArgumentException("Utilize o editor nutricional.");
        plan.setSessionGuides(null);
        validateEditedPrescription(plan, profile, true, false, true);
        plan.setPrimaryDiagnosis(null);
        recordReview(plan, profile, reviewer);
        String key = gerarCaminhoPadrao(username);
        planoStorage.save(key, plan);
        return planoRegistoHelper.upsert(username, profile, key, null, 1, false,
                EstadoPedido.PENDENTE, null, reviewer);
    }

    @Override
    @Transactional
    public void publishReviewedPlan(TrainingPlanResponse plan, String reviewer, String planId) {
        saveValidatedEdit(plan, planId, reviewer);
    }

    private void saveValidatedEdit(TrainingPlanResponse plan, String planId, String reviewer) {
        if (planId == null || planId.isBlank()) throw new IllegalArgumentException("Indique o identificador do plano.");
        UUID id = UUID.fromString(planId);
        PlanoResponseDTO existing = planoService.lockPlanForUpdate(id);
        if (reviewer != null && !reviewer.equals(existing.getEspecialista())) {
            throw new org.springframework.security.access.AccessDeniedException("O especialista responsável mudou.");
        }
        TrainingPlanResponse stored = planoStorage.load(existing.getLink())
                .orElseThrow(() -> new EntityNotFoundException("Conteúdo do plano não encontrado."));
        UserProfileRequest profile = stored.getUserProfile();
        if (profile == null) throw new IllegalArgumentException("O plano não contém um perfil recuperável.");
        if (reviewer == null) clinicalEligibility.requireAutomaticEligibility(profile);

        boolean clinical = stored.getClinicalPlan() != null && !stored.getClinicalPlan().isEmpty();
        if (reviewer == null && clinicalEligibility.requiresReviewForExecution(stored)) {
            throw new com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException(
                    "A alteração de um plano clínico requer nova revisão profissional.");
        }

        if (stored.getDeterministicPrescription() != null) {
            if (reviewer == null || !java.util.Objects.equals(stored.getPlan(), plan.getPlan())) {
                throw new IllegalArgumentException("Nesta versão DEV, a revisão da prescrição exige manter a dose original.");
            }
            plan = stored;
            recordReview(plan, profile, reviewer);
            planoStorage.save(existing.getLink(), plan);
            planoService.markReviewedRevisionPending(id);
            return;
        }

        boolean historical = reviewer != null && stored.getValidationStatus() == null
                && stored.getClinicalReview() == null && existing.getAprovadoEm() == null
                && ("FINALIZADO".equals(existing.getEstadoPedido()) || "PENDENTE".equals(existing.getEstadoPedido()));
        if (historical) {
            sincronizarBlocosComPlanoClassico(stored);
            enrichHistoricalIds(stored);
            if (java.util.Objects.equals(stored.getPlan(), plan.getPlan())) {
                // Validate the request copy: the validator enriches exercises from today's catalogue.
                trainingValidator.validateHistoricalReview(plan.getPlan(), profile, existing.isDeload(), exerciseCatalog.getExerciseDictionary());
                planoStorage.recordHistoricalReview(existing.getLink(), new TrainingPlanResponse.ClinicalReview(
                        reviewer, java.time.Instant.now(),
                        com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService.POLICY_VERSION));
                return;
            }
            if ("FINALIZADO".equals(existing.getEstadoPedido())) {
                throw new IllegalArgumentException("A prescrição mudou. Reabra o plano antes da revisão.");
            }
        }

        plan.setSessionGuides(null);
        plan.setDietPlan(stored.getDietPlan());
        validateEditedPrescription(plan, profile, clinical, existing.isDeload(), reviewer != null);
        plan.setPrimaryDiagnosis(stored.getPrimaryDiagnosis());
        if (reviewer == null) plan.setSafetyDirectives(stored.getSafetyDirectives());
        recordReview(plan, profile, reviewer);
        planoStorage.save(existing.getLink(), plan);
        planoService.markReviewedRevisionPending(id);
    }

    private void validateEditedPrescription(TrainingPlanResponse plan, UserProfileRequest profile, boolean clinical,
                                            boolean deload, boolean professionallyReviewed) {
        // The editable classic list is authoritative, including for previously mirrored clinical plans.
        trainingValidator.validateForPublication(plan.getPlan(), profile,
                deload, professionallyReviewed,
                exerciseCatalog.getExerciseDictionary());
        if (clinical) {
            plan.setClinicalPlan(plan.getPlan().stream()
                    .map(day -> new ClinicalDay(day.getDay(), day.getExercises())).toList());
        } else {
            plan.setClinicalPlan(List.of());
        }

    }

    private void recordReview(TrainingPlanResponse plan, UserProfileRequest profile, String reviewer) {
        plan.setPrimaryObjective(profile.getObjective());
        plan.setClinicalReview(reviewer == null ? null : new TrainingPlanResponse.ClinicalReview(
                reviewer, java.time.Instant.now(),
                com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService.POLICY_VERSION));
        plan.setValidationStatus(reviewer == null ? "VALIDACAO_TECNICA" : "REVISTO_POR_PROFISSIONAL");
        plan.setReviewRequiredForEdits(reviewer != null);
        configurarNovoPlano(plan, profile);

    }

    @Override
    @Transactional
    public void associateConfirmed(UUID planId, UUID clientId) {
        var actor = currentActor();
        if (actor == null || !actor.isAuthenticated()
                || actor.getAuthorities().stream().noneMatch(a -> "ROLE_ESPECIALISTA".equals(a.getAuthority()))
                || !planoService.eligibleSpecialist(UUID.fromString(actor.getName()))
                || !planoService.eligibleAssociationClient(clientId))
            throw new org.springframework.security.access.AccessDeniedException("Associação não autorizada.");
        associate(planId.toString(), clientId.toString(), true);
    }

    @Override
    @Transactional
    public void associarPlanoAConta(String planId, String novoUsername) {
        associate(planId, novoUsername, false);
    }

    private void associate(String planId, String novoUsername, boolean confirmed) {
        if (isBlank(novoUsername)) throw new IllegalArgumentException("Indique a conta do praticante.");
        PlanoResponseDTO plano = planoService.lockPlanForUpdate(UUID.fromString(planId));
        var actor=currentActor();
        if (actor == null || !actor.getName().equals(plano.getEspecialista())
                || (!confirmed && !planoService.canPrescribeFor(novoUsername, actor.getName())))
            throw new org.springframework.security.access.AccessDeniedException("Associação não autorizada.");
        boolean privateDraft = com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization.privateDraft(plano);
        if (privateDraft) {
            var stored = planoStorage.load(plano.getLink()).orElseThrow(EntityNotFoundException::new);
            prescriptionGeneration.orElseThrow().validateAssociation(plano, stored, novoUsername, currentActor());
            planoStorage.save(plano.getLink(), stored);
        }
        if (!privateDraft) planoStorage.load(plano.getLink()).map(content -> {
            if (content.getUserProfile() == null) throw new IllegalStateException("Perfil indisponível.");
            boolean hadReview = content.getClinicalReview() != null;
            content.getUserProfile().setStudentUsername(novoUsername);
            if (hadReview) {
                content.setClinicalReview(null);
                content.setValidationStatus("LEGADO_SEM_REVISAO_REGISTADA");
                content.setReviewRequiredForEdits(true);
            }
            planoStorage.save(plano.getLink(), content);
            return hadReview;
        }).orElseThrow(EntityNotFoundException::new);

        PlanoRequestDTO dto = PlanoRequestDTO.builder()
                .nomeAluno(novoUsername)
                .objetivo(plano.getObjetivo())
                .especialista(plano.getEspecialista())
                .estadoPlano(EstadoPlano.valueOf(plano.getEstadoPlano()))
                .estadoPedido("FECHADO".equals(plano.getEstadoPedido()) ? EstadoPedido.FECHADO : EstadoPedido.PENDENTE)
                .link(plano.getLink())
                .recommended(privateDraft ? novoUsername : plano.getRecommended())
                .semanaCiclo(plano.getSemanaCiclo())
                .deload(plano.isDeload())
                .contaAssociada(true)
                .alunoTempId(null)
                .build();

        planoService.updatePlano(planId, dto);
    }

    // =========================================================================
    // Histórico de progresso
    // =========================================================================

    @Override
    @Transactional
    public void saveProgressLogs(List<ExerciseProgressLog> logs, String username, String planId) {
        if (logs == null || logs.isEmpty()) return;

        LocalDateTime agora = LocalDateTime.now();
        List<ExerciseHistoryEntity> entities = logs.stream()
                .map(item -> ExerciseHistoryEntity.builder()
                        .username(username)
                        .planId(planId)
                        .exerciseName(item.getExerciseName())
                        .muscleGroup(item.getMuscleGroup())
                        .cargaSugerida(isBlank(item.getWeight()) ? item.getCargaAtual() : item.getWeight())
                        .registeredAt(agora)
                        .clientDate(item.getDate())
                        .build())
                .toList();

        exerciseHistoryRepository.saveAll(entities);
    }

    @Override
    public List<ExerciseHistoryResponse> getProgressLogs(String exerciseName, String username) {
        var entities = exerciseHistoryRepository
                .findByUsernameAndExerciseNameOrderByRegisteredAtDesc(username, exerciseName);
        return exerciseHistoryMapper.toResponseList(entities);
    }

    // =========================================================================
    // Storage
    // =========================================================================

    // Os nomes loadFromS3/saveToS3 mantêm-se por causa da interface TrainingPlanService
    // (e dos controllers que a usam). Por dentro: lê do S3 e, se der erro ou não existir, da BD.
    @Override
    public Optional<TrainingPlanResponse> loadFromS3(String key) {
        Optional<TrainingPlanResponse> response = planoStorage.load(key);
        response.ifPresent(plan -> {
            sincronizarBlocosComPlanoClassico(plan);
            boolean needsReview = clinicalEligibility.requiresReviewForExecution(plan);
            plan.setReviewRequiredForEdits(needsReview);
            if (plan.getClinicalReview() != null && ClinicalEligibilityService.POLICY_VERSION
                    .equals(plan.getClinicalReview().policyVersion())) {
                plan.setValidationStatus("REVISTO_POR_PROFISSIONAL");
            } else if (needsReview && !"AGUARDA_REVISAO".equals(plan.getValidationStatus())) {
                plan.setValidationStatus("LEGADO_SEM_REVISAO_REGISTADA");
            }
        });
        return response;
    }

    @Override
    public void saveToS3(String key, TrainingPlanResponse plan) {
        planoStorage.save(key, plan);
    }

    // =========================================================================
    // Persistência do plano (BD + storage)
    // =========================================================================

    private void salvarDadosDoPlano(String username, UserProfileRequest request, String key,
                                    TrainingPlanResponse plan, String planId, boolean update,
                                    int semanaCiclo, boolean deload) {
        // 1. Conteúdo primeiro: se falhar, o registo nunca aponta para um ficheiro inexistente
        //    e o plano ativo anterior mantém-se. Um órfão no storage é inofensivo.
        saveToS3(key, plan);

        // 2. Só depois o registo na BD
        if (update) {
            if (isAlunoSemConta(request)) {
                planoService.prepararNovoPlanoAtivoPorAlunoTempId(request.getAlunoTempId());
            } else {
                planoService.prepararNovoPlanoAtivo(username);
            }
        }

        if (planId == null || planId.isBlank()) {
            criarRegistoDoPlano(username, request, key, semanaCiclo, deload);
        } else {
            atualizarRegistoDoPlano(planId, username, request, key, semanaCiclo, deload);
        }
    }

    private void criarRegistoDoPlano(String username, UserProfileRequest request, String key,
                                     int semanaCiclo, boolean deload) {
        boolean semConta = isAlunoSemConta(request);
        boolean temNomeAluno = temNomeAluno(request);

        PlanoRequestDTO dto = PlanoRequestDTO.builder()
                .nomeAluno(temNomeAluno ? request.getStudentName() : username)
                .objetivo(request.getObjective())
                .especialista(resolverEspecialista(request, username))
                .estadoPlano(EstadoPlano.ATIVO)
                .estadoPedido(EstadoPedido.FINALIZADO)
                .link(key)
                .recommended(temNomeAluno ? request.getRecommended() : username)
                .semanaCiclo(semanaCiclo)
                .deload(deload)
                .contaAssociada(!semConta)
                .alunoTempId(semConta ? request.getAlunoTempId() : null)
                .build();

        planoService.createPlano(dto);
    }

    private void atualizarRegistoDoPlano(String planId, String username, UserProfileRequest request, String key,
                                         int semanaCiclo, boolean deload) {
        PlanoResponseDTO existente = buscarPlanoPorId(planId)
                .orElseThrow(() -> new EntityNotFoundException("Plano não encontrado para o ID: " + planId));

        String especialista = existente.getEspecialista();

        PlanoRequestDTO dto = PlanoRequestDTO.builder()
                .nomeAluno(existente.getNomeAluno())
                .objetivo(existente.getObjetivo())
                .especialista(especialista)
                .estadoPlano(EstadoPlano.ATIVO)
                .estadoPedido(EstadoPedido.FINALIZADO)
                .link(key)
                .recommended(existente.getRecommended())
                .semanaCiclo(semanaCiclo)
                .deload(deload)
                .contaAssociada(existente.isContaAssociada())
                .alunoTempId(existente.getAlunoTempId())
                .build();

        planoService.updatePlano(planId, dto);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private Optional<PlanoResponseDTO> buscarPlanoPorId(String planId) {
        if (planId == null || planId.isBlank()) return Optional.empty();
        try {
            return Optional.ofNullable(planoService.getByPlanoById(UUID.fromString(planId)));
        } catch (IllegalArgumentException e) {
            log.warn("[buscarPlanoPorId] planId inválido: '{}'", planId);
            return Optional.empty();
        }
    }

    private String buscarChaveDoPlano(String planId, String username, UserProfileRequest request) {
        Optional<String> linkDoPlano = buscarPlanoPorId(planId)
                .map(PlanoResponseDTO::getLink)
                .filter(this::isLinkValido);
        if (linkDoPlano.isPresent()) return linkDoPlano.get();
        if (request == null && planId != null && !planId.isBlank())
            throw new EntityNotFoundException("Conteúdo do plano indisponível.");

        if (request != null) return gerarCaminhoPadrao(username);

        return planoService.findAtivoAndConcluidoByUsername(username)
                .map(PlanoResponseDTO::getLink)
                .filter(this::isLinkValido)
                .orElseGet(() -> gerarCaminhoPadrao(username));
    }

    private String gerarCaminhoPadrao(String username) {
        String pasta = s3Folder.endsWith("/") ? s3Folder : s3Folder + "/";
        String timestamp = LocalDateTime.now().format(TIMESTAMP_FORMAT);
        return String.format("%s%s/plan/%s_%s_%s.json", pasta, username, username, timestamp, UUID.randomUUID());
    }

    private void validatePhase(UserProfileRequest request, String owner) {
        boolean automatic = request.isAutomaticPhase() || (prescriptionGeneration.isPresent()
                && request.getPrescriptionIntake() != null && (request.getProtocol() == null || request.getProtocol().isBlank()));
        String expected = request.getProtocol();
        profileValidation.validate(request, prescriptionGeneration.isPresent());
        if (!automatic) return;
        var engine = prescriptionGeneration.orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "V1_GENERATOR_UNAVAILABLE"));
        var recommendation = engine.recommend(request, owner, currentActor());
        if (recommendation.recommended() == null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "REVIEW_REQUIRED");
        if (expected != null && !expected.isBlank() && !expected.equals(recommendation.recommended()))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "PHASE_RECOMMENDATION_CHANGED");
        request.setProtocol(recommendation.recommended());
    }

    private org.springframework.security.core.Authentication currentActor() {
        return org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
    }

    private void configurarNovoPlano(TrainingPlanResponse plan, UserProfileRequest request) {
        plan.setIsExistingPlan(true);
        plan.setUserProfile(request);
    }

    private boolean isAlunoSemConta(UserProfileRequest request) {
        return request != null && !isBlank(request.getAlunoTempId());
    }

    /** Com nome de aluno, quem pede é o especialista; caso contrário o plano é pessoal. */
    private String resolverEspecialista(UserProfileRequest request, String username) {
        return temNomeAluno(request) ? username : SEM_ESPECIALISTA;
    }

    private boolean temNomeAluno(UserProfileRequest request) {
        return request != null && !isBlank(request.getStudentName());
    }

    private boolean isLinkValido(String link) {
        return !isBlank(link);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list != null ? list : List.of();
    }
}
