package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.PatologiaInferida;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.ClinicalDay;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import com.aneto.registo_horas_service.planos.service.ExerciseVideoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

@Component
@Slf4j
@RequiredArgsConstructor
public class TrainingValidator {

    private final ExerciseVideoService exerciseVideoService;
    private static final Pattern RPE = Pattern.compile(
            "(?i)^(?:RPE\\s*)?(\\d{1,2}(?:[.,]\\d+)?)(?:\\s*[-–]\\s*(\\d{1,2}(?:[.,]\\d+)?))?(?:\\s*\\([^)]*\\))?$");

    private static final List<String> EXERCICIOS_PROIBIDOS_LOMBAR = List.of(
            "Agachamento Livre", "Levantamento Terra", "Good Morning", "Good Morning com Barra Z",
            "Agachamento Zercher", "Jefferson Curl", "Thruster", "Agachamento com Barra"
    );

    public static String normalizeMuscleGroup(String rawGroup) {
        if (rawGroup == null || rawGroup.isBlank()) {
            return rawGroup;
        }
        String trimmed = rawGroup.trim();
        if (trimmed.toLowerCase(Locale.ROOT).contains("mobilidade")) {
            return "MOBILIDADE";
        }
        return trimmed;
    }

    public void validateForPublication(List<TrainingDay> days,
                                       com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest profile,
                                       boolean deload, boolean professionallyReviewed, Map<String, List<String>> catalog) {
        validatePrescription(days,profile,deload,professionallyReviewed,catalog,false);
    }

    /** Only for a locked, unchanged pre-engine prescription checked by the assigned specialist. */
    public void validateHistoricalReview(List<TrainingDay> days,
            com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest profile, boolean deload,
            Map<String,List<String>> catalog) {
        validatePrescription(days,profile,deload,true,catalog,true);
    }

    private void validatePrescription(List<TrainingDay> days,
            com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest profile, boolean deload,
            boolean professionallyReviewed, Map<String,List<String>> catalog, boolean unchangedHistorical) {
        if (days == null || days.isEmpty()) throw new IllegalArgumentException("O plano não contém sessões.");
        int expectedDays = profile.getFrequencyPerWeek() == null ? days.size() : profile.getFrequencyPerWeek();
        validarDias(days, expectedDays, professionallyReviewed, TrainingUtils.isFocoGluteo(profile.getObjective()),
                profile.getPathology(), null);
        double maxEffort = professionallyReviewed ? 10 : TrainingProtocol.fromId(profile.getProtocol())
                .resolveTargetRpe("sedentary".equalsIgnoreCase(profile.getExerciseHistory()), deload, false).maxRpe();
        Set<String> catalogNames = TrainingUtils.flattenDictionary(catalog);
        for (TrainingDay day : days) {
            for (TrainingExercise exercise : day.getExercises()) {
                if (exercise == null || exercise.getName() == null) {
                    throw new IllegalArgumentException("Escolha um exercício válido do catálogo.");
                }
                if (unchangedHistorical && exercise.getExerciseId() == null) {
                    if (exercise.getName().isBlank()) throw new IllegalArgumentException("Exercício histórico sem nome. Verifique a prescrição.");
                    validateEffort(exercise.getRpe(), maxEffort, professionallyReviewed);
                    continue; // Do not infer a catalogue identity or replace a historical video.
                }
                var item = resolveCatalogIdentity(exercise);
                if (item.isEmpty() && !catalogNames.contains(exercise.getName())) {
                    throw new IllegalArgumentException("Escolha um exercício válido do catálogo.");
                }
                item.ifPresent(canonical -> exercise.setName(canonical.name()));
                validateEffort(exercise.getRpe(), maxEffort, professionallyReviewed);
                exercise.setMuscleGroup(item.map(com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO::category)
                        .orElseGet(() -> TrainingUtils.encontrarCategoria(exercise.getName(), catalog)));
                exercise.setVideoUrl(item.map(com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO::videoUrl)
                        .orElseGet(() -> exerciseVideoService.getVideoUrl(exercise.getName())));
            }
        }
    }

    private void validateEffort(String rpe, double maximum, boolean professionallyReviewed) {
        if (professionallyReviewed && (rpe == null || rpe.isBlank())) return;
        var effort = RPE.matcher(rpe == null ? "" : rpe.strip());
        if (!effort.matches()) throw new IllegalArgumentException("Informe um RPE numérico válido para cada exercício.");
        double lower = Double.parseDouble(effort.group(1).replace(',', '.'));
        double upper = effort.group(2) == null ? lower : Double.parseDouble(effort.group(2).replace(',', '.'));
        if (lower < 1 || upper < lower || upper > maximum) {
            throw new IllegalArgumentException("O RPE excede a intensidade autorizada para o perfil e o protocolo.");
        }
    }

    public void validarPlanoGerado(List<TrainingDay> plan, List<ClinicalDay> clinicalPlan,
                                   int diasEsperados, boolean clinico, boolean focoGluteo,
                                   String relatorioMedico, String relatorioVisbody) {
        if (!clinico || !plan.isEmpty()) {
            validarDias(plan, diasEsperados, false, focoGluteo, relatorioMedico, relatorioVisbody);
        }
        if (clinico || !clinicalPlan.isEmpty()) {
            List<TrainingDay> diasClinicos = clinicalPlan.stream()
                    .map(dia -> new TrainingDay(dia.getDay(), dia.getExercises()))
                    .toList();
            validarDias(diasClinicos, diasEsperados, true, focoGluteo, relatorioMedico, relatorioVisbody);
        }
    }

    private void validarDias(List<TrainingDay> dias, int diasEsperados, boolean clinico,
                             boolean focoGluteo, String relatorioMedico, String relatorioVisbody) {
        if (diasEsperados < 1 || dias.size() != diasEsperados) {
            throw new IllegalArgumentException("O plano deve conter exatamente " + diasEsperados + " dias.");
        }

        Set<String> nomes = new HashSet<>();
        for (TrainingDay dia : dias) {
            if (dia == null || dia.getDay() == null || dia.getDay().isBlank() ||
                    !nomes.add(dia.getDay().strip().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Cada dia deve ter um nome distinto.");
            }
            if (dia.getExercises() == null || dia.getExercises().isEmpty()) {
                throw new IllegalArgumentException("O dia " + dia.getDay() + " deve conter exercícios.");
            }
        }

        validarSequenciaDias(dias, focoGluteo, clinico && diasEsperados == 2);
        validarSegurancaLombarEVisbody(dias, relatorioMedico, relatorioVisbody);
        validarProporcaoUpperVisbody(dias, relatorioVisbody);
    }

    private void validarSegurancaLombarEVisbody(List<TrainingDay> plan, String medicalReportText, String reportVisbodyText) {

        String medicoLower = medicalReportText != null ? medicalReportText.toLowerCase() : "";
        String visbodyLower = reportVisbodyText != null ? reportVisbodyText.toLowerCase() : "";

        boolean temLesaoLombar = medicoLower.contains("lombar")
                || medicoLower.contains("anterolistese")
                || medicoLower.contains("retrolistese")
                || medicoLower.contains("discal")
                || medicoLower.contains("discopatia")
                || visbodyLower.contains("anteversão")
                || visbodyLower.contains("pélvica");

        if (!temLesaoLombar) return;

        for (TrainingDay day : plan) {
            if (day.getExercises() == null) continue;
            for (TrainingExercise ex : day.getExercises()) {
                if (ex == null || ex.getName() == null) continue;
                for (String proibido : EXERCICIOS_PROIBIDOS_LOMBAR) {
                    if (ex.getName().strip().equalsIgnoreCase(proibido)) {
                        log.error("[BLOQUEIO DE SEGURANÇA] Exercício proibido detetado: '{}' no dia '{}'", ex.getName(), day.getDay());
                        throw new IllegalArgumentException(
                                "VIOLAÇÃO CRÍTICA DE SEGURANÇA MÉDICA: O exercício '" + ex.getName() +
                                        "' é estritamente PROIBIDO para utentes com diagnóstico de lesão lombar/anteversão."
                        );
                    }
                }
            }
        }
    }

    public TrainingExercise enrichExercise(TrainingExercise ex, Set<String> validNames, String pathologyText) {
        if (ex == null || ex.getName() == null) {
            throw new IllegalArgumentException("Exercício recebido do modelo de IA não contém nome válido.");
        }

        var canonical = resolveCatalogIdentity(ex);
        String correctedName = canonical
                .map(com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO::name)
                .orElseGet(() -> ex.getName().strip());

        if (canonical.isEmpty() && !validNames.contains(correctedName)) {
            log.error("[ALERTA DE INVENTÁRIO] Nome fora do dicionário oficial: '{}' (original: '{}')", correctedName, ex.getName());
            throw new RuntimeException("Exercício fora do inventário: \"" + ex.getName() + "\". Substitui por um nome do dicionário.");
        }

        String finalUrl = canonical.map(com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO::videoUrl)
                .orElseGet(() -> exerciseVideoService.getVideoUrl(correctedName));
        String normalizedGroup = normalizeMuscleGroup(ex.getMuscleGroup());

        return ex.toBuilder()
                .name(correctedName)
                .muscleGroup(normalizedGroup)
                .videoUrl(finalUrl)
                .date(java.time.LocalDate.now().toString())
                .build();
    }

    private Optional<com.aneto.registo_horas_service.planos.dto.ExerciseCatalogItemDTO> resolveCatalogIdentity(TrainingExercise exercise) {
        if (exercise.getExerciseId() != null) {
            var match = exerciseVideoService.getCatalogItem(exercise.getExerciseId())
                    .filter(item -> item.name().strip().equals(exercise.getName().strip()));
            if (match.isEmpty()) throw new IllegalArgumentException("O ID não corresponde ao exercício do catálogo.");
            return match;
        }
        var match = exerciseVideoService.getCatalogItem(exercise.getName());
        match.ifPresent(item -> exercise.setExerciseId(item.id()));
        return match;
    }

    private void validarSequenciaDias(List<TrainingDay> plan, boolean aplicaFocoGluteoExtremo,
                                      boolean permiteFullbodyConsecutivo) {
        String categoriaAnterior = null;
        for (TrainingDay day : plan) {
            String categoriaAtual = extrairCategoriaDia(day.getDay());
            boolean repeticaoPermitida = (aplicaFocoGluteoExtremo && "LEGS".equalsIgnoreCase(categoriaAtual))
                    || (permiteFullbodyConsecutivo && "FULLBODY".equalsIgnoreCase(categoriaAtual));
            if (categoriaAtual != null && categoriaAtual.equalsIgnoreCase(categoriaAnterior) && !repeticaoPermitida) {
                throw new RuntimeException("Repetição de categoria em dias consecutivos: \"" + categoriaAtual + "\" (dia \"" + day.getDay() + "\").");
            }
            categoriaAnterior = categoriaAtual;
        }
    }

    public String extrairCategoriaDia(String dayLabel) {
        if (dayLabel == null) return null;
        int idxTraco = dayLabel.indexOf('-');
        int idxDoisPontos = dayLabel.indexOf(':');
        if (idxTraco == -1 || idxDoisPontos == -1 || idxDoisPontos <= idxTraco) return null;
        return dayLabel.substring(idxTraco + 1, idxDoisPontos).trim();
    }

    private void validarProporcaoUpperVisbody(List<TrainingDay> plan, String reportVisbodyText) {
        if (reportVisbodyText == null || reportVisbodyText.isBlank()) return;

        boolean temProtracaoOmbros = reportVisbodyText.toLowerCase().contains("protração")
                || reportVisbodyText.toLowerCase().contains("enrolados")
                || reportVisbodyText.toLowerCase().contains("cabeça projetada");

        if (!temProtracaoOmbros) return;

        for (TrainingDay day : plan) {
            if (day.getDay() != null && day.getDay().toUpperCase().contains("UPPER")) {
                long exPeito = day.getExercises().stream()
                        .filter(e -> e.getMuscleGroup() != null && e.getMuscleGroup().equalsIgnoreCase("Peito"))
                        .count();

                long exCostasEOmbros = day.getExercises().stream()
                        .filter(e -> e.getMuscleGroup() != null &&
                                (e.getMuscleGroup().equalsIgnoreCase("Costas")
                                        || e.getMuscleGroup().equalsIgnoreCase("Costas / Cintura Escapular")
                                        || e.getMuscleGroup().equalsIgnoreCase("Ombros")
                                        || e.getMuscleGroup().equalsIgnoreCase("Reabilitação")
                                        || e.getMuscleGroup().equalsIgnoreCase("MOBILIDADE")
                                        || e.getMuscleGroup().toLowerCase().contains("escapul")))
                        .count();

                if (exPeito >= exCostasEOmbros) {
                    log.warn("[BLOQUEIO POSTURAL] Dia UPPER com {} ex. de Peito e {} de Costas/Ombros.", exPeito, exCostasEOmbros);
                    throw new IllegalArgumentException(
                            "VIOLAÇÃO DE CORREÇÃO POSTURAL: Utente apresenta ombros enrolados. " +
                                    "O número de exercícios de Costas/Cadeia Posterior (" + exCostasEOmbros + ") deve ser o dobro em relação ao Peito (" + exPeito + ")."
                    );
                }
            }
        }
    }

    private static final Map<String, String> ACHADOS_MEDICOS_PARA_PATOLOGIA = Map.ofEntries(
            Map.entry("retrolistese", "Lesão Lombar"),
            Map.entry("discopatia", "Lesão Lombar"),
            Map.entry("protrusão discal", "Hérnia de Disco"),
            Map.entry("protrusao discal", "Hérnia de Disco"),
            Map.entry("hérnia discal", "Hérnia de Disco"),
            Map.entry("hernia discal", "Hérnia de Disco"),
            Map.entry("radicular", "Lesão Lombar"),
            Map.entry("lombar", "Lesão Lombar"),
            Map.entry("espondilose", "Lesão Lombar"),
            Map.entry("anterolistese", "Lesão Lombar"),
            Map.entry("escoliose", "Lesão Lombar"),
            Map.entry("manguito rotador", "Lesão Ombro"),
            Map.entry("bursite subacromial", "Lesão Ombro"),
            Map.entry("menisco", "Lesão Joelho"),
            Map.entry("ligamento cruzado", "Lesão Joelho"),
            Map.entry("condromalácia", "Lesão Joelho")
    );

    public PatologiaInferida inferirPatologiaDoRelatorio(String medicalReportText) {
        if (medicalReportText == null || medicalReportText.isBlank()) return null;
        String lower = medicalReportText.toLowerCase();

        LinkedHashMap<String, List<String>> categoriaParaTermos = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : ACHADOS_MEDICOS_PARA_PATOLOGIA.entrySet()) {
            if (lower.contains(entry.getKey())) {
                categoriaParaTermos
                        .computeIfAbsent(entry.getValue(), k -> new ArrayList<>())
                        .add(entry.getKey());
            }
        }

        if (categoriaParaTermos.isEmpty()) return null;

        String categoriasJuntas = String.join(", ", categoriaParaTermos.keySet());
        Set<String> todosTermos = categoriaParaTermos.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return new PatologiaInferida(categoriasJuntas, todosTermos);
    }
}
