package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.aneto.registo_horas_service.planos.modelos.TrainingUtils.*;

@Component
@Slf4j
@RequiredArgsConstructor
public class Training {

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;
    private final ExerciseVideoService exerciseVideoService;
    private final TrainingValidator trainingValidator;
    private final TrainingPromptBuilder promptBuilder;
    private final ClinicalEligibilityService clinicalEligibilityService;

    @org.springframework.beans.factory.annotation.Value("${training.generation.max-retries:5}")
    private int retries = 5;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.core.env.Environment environment;

    public TrainingPlanResponse generateTrainingPlan(UserProfileRequest userRequest, List<String> exerciciosDoS3, int weekNumber) {
        if (environment != null && environment.matchesProfiles("cert47"))
            throw new IllegalStateException("Gerador legado bloqueado em certificação.");
        if (retries < 0 || retries > 5) throw new IllegalArgumentException("Repetições inválidas");

        clinicalEligibilityService.requireAutomaticEligibility(userRequest);
        if (userRequest.getWeeklyPreferences() != null) {
            throw new IllegalArgumentException("Use o gerador de prescrição determinístico para personalizar a semana.");
        }

        log.info("[TrainingPlan] Início da geração. Semana: {}", weekNumber);

        String genderText = (userRequest.getGender() != null) ? userRequest.getGender().name() : "MALE";
        String bodyTypeText = (userRequest.getBodyType() != null) ? userRequest.getBodyType().name() : "ECTOMORPH";

        String durationText = defaultIfEmpty(userRequest.getDurationPerSession(), "60 minutos");
        int totalMinutos = extrairMinutosTotais(durationText);
        int volumeIdealBase = Math.max(6, totalMinutos / 7);

        boolean isDeloadWeek = false;
        int volumeIdeal = volumeIdealBase;

        String pathologyText = resolverPatologiaCompleta(userRequest);
        boolean pathologyEspecifica = !pathologyText.contains("Nenhuma")
                || userRequest.getMedicalReportText() != null
                || userRequest.getReportVisbobyText() != null;

        Macros macros = MacroCalculator.calculate(
                userRequest.getWeightKg(), userRequest.getHeightCm(), userRequest.getAge(),
                genderText, bodyTypeText,
                userRequest.getBodyFat() != null ? userRequest.getBodyFat() : 15.0,
                userRequest.getMealsPerDay() != null ? userRequest.getMealsPerDay() : 6
        );

        Map<String, List<String>> exerciseDictionary = carregarDicionario();
        Map<String, Map<String, List<String>>> exerciseDictionaryComSub = carregarDicionarioComSubcategoria(exerciseDictionary);

        boolean isGluteFocus = isFocoGluteo(userRequest.getObjective());

        String userPrompt = promptBuilder.buildUserPrompt(
                userRequest, weekNumber, isDeloadWeek, volumeIdeal, totalMinutos,
                pathologyText, pathologyEspecifica, macros, exerciseDictionary,
                exerciseDictionaryComSub, exerciciosDoS3,
                isGluteFocus
        );

        TrainingPlanResponse resultado = executeGeneration(
                userPrompt, totalMinutos, exerciseDictionary,
                pathologyText, exerciciosDoS3, pathologyEspecifica,
                userRequest.getWeightKg(), isDeloadWeek, userRequest
        );

        resultado.setSummary(garantirFechoMotivacional(resultado.getSummary(), userRequest, isDeloadWeek, weekNumber));
        resultado.setReviewRequiredForEdits(false);
        return resultado;
    }

    private TrainingPlanResponse executeGeneration(
            String prompt, int totalMinutos, Map<String, List<String>> exerciseDictionary,
            String pathologyText, List<String> exerciciosAnteriores, boolean pathologyEspecifica,
            Double weightKg, boolean isDeloadWeek, UserProfileRequest userRequest) {

        Set<String> validNames = flattenDictionary(exerciseDictionary);
        Set<String> nomesAnteriores = (exerciciosAnteriores == null ? List.<String>of() : exerciciosAnteriores).stream()
                .map(nome -> normalizeExerciseName(nome, validNames))
                .collect(Collectors.toSet());

        OpenAiChatOptions jsonModeOptions = OpenAiChatOptions.builder()
                .withResponseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build())
                .build();

        String promptBaseSanitizado = sanitizarJsonDecimais(prompt);
        String ultimoFeedbackErro = "";

        for (int attempt = 0; attempt <= retries; attempt++) {
            Set<String> nomesUsadosNestaTentativa = new HashSet<>();
            try {
                String promptFinal = ultimoFeedbackErro.isEmpty()
                        ? promptBaseSanitizado
                        : sanitizarJsonDecimais(promptBaseSanitizado + ultimoFeedbackErro);

                Prompt promptComJsonMode = new Prompt(new UserMessage(promptFinal), jsonModeOptions);

                ChatResponse chatResponse = chatModel.call(promptComJsonMode);


                String cleanedJson = cleanMarkdown(chatResponse.getResult().getOutput().getContent());
                TrainingPlanResponse response = objectMapper.readValue(cleanedJson, TrainingPlanResponse.class);

                List<TrainingDay> updatedPlan = enriquecerListaDeDias(
                        response.getPlan(),
                        TrainingDay::getDay,
                        TrainingDay::getExercises,
                        TrainingDay::new,
                        validNames,
                        pathologyText,
                        exerciseDictionary,
                        weightKg,
                        totalMinutos,
                        nomesUsadosNestaTentativa
                );

                trainingValidator.validateForPublication(updatedPlan, userRequest, isDeloadWeek, false, exerciseDictionary);

                return TrainingPlanResponse.builder()
                        .isExistingPlan(false)
                        .userProfile(userRequest)
                        .summary("Plano de exercício para o objetivo selecionado.")
                        .plan(updatedPlan)
                        .primaryObjective(userRequest.getObjective())
                        .validationStatus("VALIDACAO_TECNICA")
                        .dietPlan(response.getDietPlan())
                        .build();

            } catch (Exception e) {
                log.warn("[Generation Retry] Tentativa {}/{} falhou. Motivo: {}", attempt + 1, retries + 1, e.getMessage());
                if (attempt >= retries) {
                    throw new RuntimeException("Falha crítica na geração do plano de treino após " + (retries + 1) + " tentativas.", e);
                }
                ultimoFeedbackErro = promptBuilder.buildFeedbackDeErro(
                        e.getMessage(),
                        nomesUsadosNestaTentativa,
                        pathologyEspecifica,
                        exerciseDictionary,
                        nomesAnteriores
                );
            }
        }
        throw new RuntimeException("Falha inesperada na geração do plano.");
    }

    private <T> List<T> enriquecerListaDeDias(
            List<T> dias,
            Function<T, String> dayNameExtractor,
            Function<T, List<TrainingExercise>> exercisesExtractor,
            BiFunction<String, List<TrainingExercise>, T> dayConstructor,
            Set<String> validNames,
            String pathologyText,
            Map<String, List<String>> exerciseDictionary,
            Double weightKg,
            int totalMinutos,
            Set<String> nomesUsadosNestaTentativa) {

        if (dias == null || dias.isEmpty()) {
            return new ArrayList<>();
        }

        List<T> updatedDays = new ArrayList<>(dias.size());
        for (T day : dias) {
            if (day == null) {
                throw new IllegalArgumentException("O plano contém um dia vazio.");
            }
            List<TrainingExercise> rawExercises = exercisesExtractor.apply(day);
            List<TrainingExercise> enrichedExercises = new ArrayList<>();

            if (rawExercises != null) {
                for (TrainingExercise ex : rawExercises) {
                    TrainingExercise enriched = trainingValidator.enrichExercise(ex, validNames, pathologyText);
                    nomesUsadosNestaTentativa.add(enriched.getName());
                    enrichedExercises.add(enriched);
                }
            }

            List<TrainingExercise> exercisesComEstimativa = anexarEstimativaCalorica(
                    enrichedExercises, exerciseDictionary, weightKg, totalMinutos
            );
            updatedDays.add(dayConstructor.apply(dayNameExtractor.apply(day), exercisesComEstimativa));
        }
        return updatedDays;
    }

    private String resolverPatologiaCompleta(UserProfileRequest userRequest) {
        String pathologyDeclarada = defaultIfEmpty(userRequest.getPathology(), "Nenhuma limitação relatada");
        PatologiaInferida patologiaInferida = trainingValidator.inferirPatologiaDoRelatorio(userRequest.getMedicalReportText());
        String pathologyInferidaRelatorio = (patologiaInferida == null) ? null : patologiaInferida.categorias();

        if (pathologyInferidaRelatorio == null || pathologyInferidaRelatorio.isBlank()) {
            return pathologyDeclarada;
        }
        if (pathologyDeclarada.contains("Nenhuma")) {
            return pathologyInferidaRelatorio;
        }
        return pathologyDeclarada + ", " + pathologyInferidaRelatorio;
    }

    private Map<String, List<String>> carregarDicionario() {
        Map<String, List<String>> dict = exerciseVideoService.getExerciseDictionary();
        if (dict == null || dict.isEmpty()) {
            throw new IllegalStateException("Catálogo de exercícios indisponível.");
        }
        return dict;
    }

    private Map<String, Map<String, List<String>>> carregarDicionarioComSubcategoria(Map<String, List<String>> fallback) {
        try {
            Map<String, Map<String, List<String>>> dictComSub = exerciseVideoService.getExerciseDictionaryComSubcategoria();
            return (dictComSub != null && !dictComSub.isEmpty()) ? dictComSub : envolverSemSubcategoria(fallback);
        } catch (Exception e) {
            return envolverSemSubcategoria(fallback);
        }
    }

    private String sanitizarJsonDecimais(String text) {
        if (text == null) return "";
        return text.replaceAll("(?<=:\\s*\\d+),(\\d+)", ".$1");
    }
}