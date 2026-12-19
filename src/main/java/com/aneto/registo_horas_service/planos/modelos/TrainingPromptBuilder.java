package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.Macros;
import com.aneto.registo_horas_service.planos.dto.MealSuggestion;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.enums.TrainingProtocol;
import com.aneto.registo_horas_service.registoHoras.models.Enum.SplitStrategy;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.aneto.registo_horas_service.planos.modelos.TrainingRuleConstants.CARDIO_OBRIGATORIO_POR_DIA_CORE;
import static com.aneto.registo_horas_service.planos.modelos.TrainingUtils.*;

@Component
public class TrainingPromptBuilder {

    public String buildUserPrompt(UserProfileRequest userRequest,
                                  int weekNumber,
                                  boolean isDeloadWeek,
                                  int volumeIdeal,
                                  int totalMinutos,
                                  String pathologyText,
                                  boolean pathologyEspecifica,
                                  Macros macros,
                                  Map<String, List<String>> exerciseDictionary,
                                  Map<String, Map<String, List<String>>> exerciseDictionaryComSub,
                                  List<String> exerciciosDoS3,
                                  boolean aplicaFocoGluteoExtremo) {

        int dias = userRequest.getFrequencyPerWeek();
        String objectiveText = defaultIfEmpty(userRequest.getObjective(), "Manutenção de saúde e bem-estar");
        String bodyTypeText = (userRequest.getBodyType() != null) ? userRequest.getBodyType().name() : "ECTOMORPH";
        String genderText = (userRequest.getGender() != null) ? userRequest.getGender().name() : "MALE";

        String weightKg = (userRequest.getWeightKg() != null)
                ? String.format(Locale.US, "%.1f", userRequest.getWeightKg())
                : "70.0";

        String durationText = defaultIfEmpty(userRequest.getDurationPerSession(), "60 minutos");

        String protocolId = (userRequest.getProtocol() == null) ? "nasm_estabilizacao" : userRequest.getProtocol();
        TrainingProtocol protocol = TrainingProtocol.fromId(protocolId);

        boolean isGluteFocus = isFocoGluteo(userRequest.getObjective());
        boolean isSedentary = "sedentary".equalsIgnoreCase(userRequest.getExerciseHistory());

        boolean temVisbody = userRequest.getReportVisbobyText() != null && !userRequest.getReportVisbobyText().isBlank();
        boolean temMedico = userRequest.getMedicalReportText() != null && !userRequest.getMedicalReportText().isBlank();
        boolean temPatologiaOuVisbody = pathologyEspecifica || temMedico || temVisbody;

        TargetRpe targetRpe = protocol.resolveTargetRpe(isSedentary, isDeloadWeek, temPatologiaOuVisbody);
        String rpeEfetivo = targetRpe.toPromptString();

        String tempoNASM = protocolId.contains("estabilização") ? "4-2-1" : protocol.getTempo();
        String listaParaEvitar = (exerciciosDoS3 == null || exerciciosDoS3.isEmpty())
                ? "Nenhum (Primeiro plano do aluno)"
                : String.join(", ", exerciciosDoS3);

        String protocoloEfetivo = isSedentary
                ? "Adaptação Anatómica (Baixa Intensidade)"
                : (isDeloadWeek ? "Deload (Redução Programada de Carga - Semana " + weekNumber + ")" : protocol.getLabel());

        String repsEfetivas = isSedentary ? "12 a 15 (longe da falha)" : protocol.getReps();
        String setsEfetivas = (isSedentary || isDeloadWeek) ? "2" : protocol.getSets();
        String descansoEfetivo = isDeloadWeek ? calcularDescansoDeload(protocol) : protocol.getRest();

        String diretrizPrioridade = buildDiretrizPrioridadeRelatorios(userRequest.getMedicalReportText(), userRequest.getReportVisbobyText());
        String diretrizPrescricaoVisbody = buildDiretrizPrescricaoVisbody(userRequest.getReportVisbobyText());
        String diretrizAjusteMetabolico = buildDiretrizAjusteMetabolicoVisbody(userRequest.getReportVisbobyText());
        String diretrizPistasMentais = buildDiretrizPistasMentais(userRequest.getReportVisbobyText());

        String diretrizNormalizacaoGrupos = """
                [PADRONIZAÇÃO DE GRUPOS MUSCULARES NO JSON]
- O campo 'muscleGroup' DEVE usar sempre o nome exato do grupo no dicionário oficial (MOBILIDADE, PEITO, COSTAS, OMBROS, PERNAS, BRAÇOS, CORE, ALONGAMENTO, REABILITAÇÃO, CARDIO, FINALIZADOR).
- NUNCA uses "Mobilidade Global" ou "Mobilidade Geral" no campo 'muscleGroup': quando o exercício for de mobilidade, o 'muscleGroup' deve ser sempre "MOBILIDADE".
                """;

        String diretrizFocoEspecial = buildDiretrizFocoEspecial(aplicaFocoGluteoExtremo, isGluteFocus, protocol, exerciseDictionaryComSub);
        String diretrizVariedade = """
                [SISTEMA DE VARIAÇÃO ANTI-PLATÔ]
- EXERCÍCIOS JÁ REALIZADOS (PROIBIDO REPETIR): %s.
- REGRA DE OURO: É estritamente proibido repetir o mesmo exercício em dias diferentes deste plano.
- TEMA: Focar em variações biomecânicas.
- RITMO OBRIGATÓRIO: O campo 'tempo' no JSON deve ser rigorosamente '%s'.
                """.formatted(listaParaEvitar, tempoNASM);

        String diretrizProtocolo = """
                DIRETRIZES TÉCNICAS E FISIOLÓGICAS (%s):
- Descreve apenas a execução do exercício. Não emitas diagnósticos, avaliações clínicas ou estados de aprovação.
- Preenche 'rpe' em cada exercício com um valor ou intervalo numérico dentro do limite abaixo.
- Séries: %s | Repetições: %s
- INTENSIDADE DE ESFORÇO (RPE / RIR): %s
- DESCANSO CIENTÍFICO: %s.
- RITMO (Tempo): %s
                """.formatted(protocoloEfetivo, setsEfetivas, repsEfetivas, rpeEfetivo, descansoEfetivo, protocol.getTempo());

        String diretrizSegurancaIniciante = isSedentary ? """
                [ALERTA DE SEGURANÇA: ALUNO SEDENTÁRIO]
- O aluno nunca treinou. É TERMINANTEMENTE PROIBIDO levar à falha concêntrica (RPE máximo 6).
- Prioridade: Estabilidade hemodinâmica. Não usar superséries.
                """ : "";

        String diretrizPeriodizacao = isDeloadWeek ? """
                [SEMANA DE DELOAD - RECUPERAÇÃO PROGRAMADA (Semana %d do ciclo)]
- VOLUME: gera EXATAMENTE %d exercícios por dia.
- INTENSIDADE: RPE máximo 5-6 em todas as séries (mínimo 4 repetições em reserva).
                """.formatted(weekNumber, volumeIdeal) : "";

        Set<String> nomesJaRealizados = (exerciciosDoS3 == null) ? Set.of() : new HashSet<>(exerciciosDoS3);
        String repertorioFiltrado = filtrarRepertorioSugerido(protocol.getSuggestedExercises(), nomesJaRealizados);

        String diretrizBiomecanica = """
                DIRETRIZES DE SELEÇÃO BIOMECÂNICA E PRESCRIÇÃO TRANSVERSAL:
1. REPERTÓRIO: %s.
2. PROIBIDOS: %s.
3. ADAPTAÇÃO CLÍNICA: Patologia declarada "%s".
4. PRESCRIÇÃO TRANSVERSAL DE REABILITAÇÃO E MOBILIDADE (NÃO RESTRINGIR A UMA ÚNICA ARTICULAÇÃO):
  - Exercícios de cintura escapular (ex.: "Libertação e Ativação Escapular com Banda", "Wall Slide (Ombro)", "Wall Angels", "Retração Escapular em Decúbito Ventral", "Ativação do Serrátil Anterior com Banda") NÃO são exclusivos para patologia do ombro: prescreve-os também para cervicalgias, hipercifose torácica, anteriorização da cabeça, prevenção e ativação pré-treino de membro superior.
  - Exercícios lombo-pélvicos (ex.: "Descompressão Lombo-Pélvica em Supino", "Basculação Pélvica em Supino", "Ponte Pélvica com Isometria", "Cat Cow") NÃO são exclusivos para lombalgias: prescreve-os também para anteversão pélvica/hiperlordose, sobrecarga da anca ou sacroilíaca, e retorno à calma/descompressão axial pós-carga.
  - Contraindicação real: Em hérnia discal lombar aguda com intolerância à flexão, evitar flexão lombar forçada sob carga e priorizar estabilização neutra ("Estabilização Lombar", "Ponte Pélvica com Isometria").
                """.formatted(repertorioFiltrado, protocol.getForbiddenExercises(), pathologyText);

        String diretrizAquecimento = buildDiretrizAquecimento(temPatologiaOuVisbody, pathologyText);

        List<String> sequenciaDias = gerarSequenciaDivisao(userRequest.getFrequencyPerWeek(), isGluteFocus, aplicaFocoGluteoExtremo);
        boolean temDiaDeCore = sequenciaDias.stream()
                .map(dia -> dia.split(":", 2)[0].trim())
                .anyMatch(categoria -> categoria.equalsIgnoreCase("CORE"));

        String diretrizTreino = buildDiretrizTreino(sequenciaDias, durationText, volumeIdeal);
        String diretrizAlimentar = buildDiretrizAlimentar(macros);
        String diretrizDetalheAlimentos = buildDiretrizDetalheAlimentos();

        boolean permiteFinalizador = targetRpe.maxRpe() >= 9 && !isSedentary && !pathologyEspecifica && !isDeloadWeek && isObjetivoCompativel(objectiveText) && totalMinutos >= 40;
        String diretrizFinalizador = permiteFinalizador ? """
                [FINALIZADOR METABÓLICO/ANAERÓBIO]
- Adiciona UM exercício FINAL de condicionamento metabólico em cada dia, na categoria FINALIZADOR (RPE 8-9).
                """ : "";

        String diretrizNomenclaturaDias = buildDiretrizNomenclaturaDias(userRequest, sequenciaDias);
        String diretrizCardioCore = temDiaDeCore ? buildDiretrizCardioCore(volumeIdeal) : "";
        String diretrizDicionario = buildDiretrizDicionario(exerciseDictionary);

        String diretrizRacioVolumePostural = buildDiretrizRacioVolumePostural(userRequest.getReportVisbobyText());

        String diretrizRelatorioMedico = buildDiretrizRelatorioMedico(userRequest.getMedicalReportText(), pathologyText);
        String diretrizRelatorioVisbody = buildDiretrizRelatorioVisbody(userRequest.getReportVisbobyText());

        String blocoDiretrizesCompletas = Stream.of(
                        diretrizPrioridade,
                        diretrizPrescricaoVisbody,
                        diretrizAjusteMetabolico,
                        diretrizPistasMentais,
                        diretrizRacioVolumePostural,
                        diretrizNormalizacaoGrupos,
                        diretrizFocoEspecial, diretrizVariedade, diretrizAquecimento,
                        diretrizSegurancaIniciante, diretrizProtocolo, diretrizBiomecanica,
                        diretrizTreino, diretrizFinalizador, diretrizPeriodizacao,
                        diretrizNomenclaturaDias, diretrizCardioCore, diretrizDicionario,
                        diretrizAlimentar, diretrizDetalheAlimentos, diretrizRelatorioMedico, diretrizRelatorioVisbody
                )
                .filter(s -> s != null && !s.isBlank())
                .collect(Collectors.joining("\n"));

        String regrasFinais = String.format(Locale.US, """
                        REGRAS CRÍTICAS DE FECHAMENTO:
1. FREQUÊNCIA COMPLETA OBRIGATÓRIA: Gera exatamente %d objetos dentro do array 'plan' (Dia 1 até Dia %d).
2. DURAÇÃO E VOLUME: O treino deve durar %d minutos. Gera EXATAMENTE %d exercícios por dia.
3. INTENSIDADE & RITMO: Respeitar a escala RPE (%s), Ritmo %s e Descanso %s.
4. TOTAIS DIETA: %d kcal, %dg Prot, %dg Carbs, %dg Fats.
5. NOMES EXATOS: Usa EXCLUSIVAMENTE os nomes exatamente como estão escritos no DICIONÁRIO OFICIAL DE EXERCÍCIOS, sem adicionar "(Slow)", "com Pausa" ou alterações de texto.
                        """,
                dias, dias, totalMinutos, volumeIdeal, rpeEfetivo, protocol.getTempo(), descansoEfetivo, macros.dailyCalories(), macros.protein(), macros.carbs(), macros.fats());

        StringBuilder jsonDaysExample = getStringBuilder(dias, protocol, descansoEfetivo, rpeEfetivo);

        String template = """
                ATUAÇÃO: Personal Trainer e Nutricionista Profissional (Portugal).
                PERFIL: %d anos, %s, %s, %.2fkg. Objetivo: %s. Patologias: %s.
                
                SISTEMA DE REGRAS TÉCNICAS:
                %s
                
                %s
                
                FORMATO JSON OBRIGATÓRIO (DEVE CONTER EXATAMENTE %d DIAS NO ARRAY 'plan'):
                {
                "summary": "Explicação técnica da estratégia %s.",
                "plan": [
                    %s
                ],
                "dietPlan": {
                    "dailyCalories": %d, "imc": %.2f, "imcCategory": "%s",
                    "macroDistribution": { "protein": "%dg", "carbs": "%dg", "fats": "%dg" },
                    "meals": [
                      {
                        "time": "08:00",
                        "description": "Pequeno-Almoço — Fonte proteica, hidratos complexos e fibra",
                        "ingredients": [
                          "2 ovos inteiros mexidos com 100ml de claras (160g total)",
                          "60g de flocos de aveia demolhados em 150ml de bebida vegetal sem açúcar",
                          "1 banana média fatiada (110g)"
                        ],
                        "calories": 0, "protein": 0, "carbs": 0, "fats": 0
                      }
                    ]
                  }
                }
                """;

        return String.format(Locale.US, template,
                userRequest.getAge(), bodyTypeText, genderText, userRequest.getWeightKg(), objectiveText, pathologyText,
                blocoDiretrizesCompletas, regrasFinais, dias, protocol.getLabel(), jsonDaysExample,
                macros.dailyCalories(), macros.imc(), macros.imcCategory(), macros.protein(), macros.carbs(), macros.fats()
        );
    }

    @NotNull
    private static StringBuilder getStringBuilder(int dias, TrainingProtocol protocol, String descansoEfetivo, String rpeEfetivo) {
        StringBuilder jsonDaysExample = new StringBuilder();
        for (int i = 1; i <= dias; i++) {
            jsonDaysExample.append(String.format(Locale.US, """
                    {
                    "day": "Dia %d - [CATEGORIA]: [FOCO]",
                    "exercises": [
                        {
                        "order": 1, "name": "...",
                        "muscleGroup": "MOBILIDADE", "movementPlane": "...", "equipment": "...",
                        "tempo": "%s", "sets": "3", "reps": "15", "rpe": "%s", "rest": "%s",
                        "weight": "0kg", "cargaAtual": "...", "videoUrl": "",
                        "details": "Instrução técnica biomecânica ajustada à postura do VisBody.", "notas": "Pista mental e proteção lombar/articular.", "date": "Data"
                        }
                      ]
                    }%s""", i, protocol.getTempo(), rpeEfetivo, descansoEfetivo, (i < dias ? ",\n    " : "")));
        }
        return jsonDaysExample;
    }

    private String buildDiretrizDetalheAlimentos() {
        return """
                [REGRA DE DETALHE DOS ALIMENTOS NO PLANO ALIMENTAR ('dietPlan.meals')]
- Em cada refeição, o campo 'description' deve identificar a refeição e resumir a função nutricional/composição (ex.: "Almoço — Fonte proteica magra, hidratos complexos e fibra").
- Cada elemento do array 'ingredients' DEVE incluir obrigatoriamente: quantidade exata (em gramas, ml ou unidade), nome do alimento e detalhe/preparo (ex.: "150g de peito de frango grelhado com ervas e limão", "180g de arroz basmati cozido", "100g de brócolos cozidos a vapor com 1 colher de chá de azeite virgem extra").
- NUNCA escrevas palavras soltas ou genéricas sem quantidade e descrição (como "Ovos", "Aveia", "Fruta", "Leite", "Peixe").
- Mantém coerência entre os ingredientes descritos e os valores de 'calories', 'protein', 'carbs' e 'fats' da refeição.
                """;
    }

    private String buildDiretrizRacioVolumePostural(String reportVisbobyText) {
        if (reportVisbobyText == null || reportVisbobyText.isBlank()) return "";

        return """
                [REGRA DE PROPORÇÃO DE VOLUME POSTURAL (RÁCIO 2:1)]
- Devido à protração de ombros e cabeça anteriorizada detetadas no VisBody:
- No dia UPPER, é OBRIGATÓRIO prescrever EXATAMENTE o dobro de exercícios para a CADEIA POSTERIOR (Costas, Trapézio Médio/Inferior e Deltóide Posterior) em relação aos exercícios de Peito.
- Exemplo para 6 exercícios no dia UPPER: 3 de Costas/Escápula, 1 de Peito, 1 de Ombro Posterior/Lateral, 1 de Braços.
                """;
    }

    private String buildDiretrizPrioridadeRelatorios(String medicalReportText, String reportVisbobyText) {
        boolean temMedico = medicalReportText != null && !medicalReportText.isBlank();
        boolean temVisbody = reportVisbobyText != null && !reportVisbobyText.isBlank();

        if (!temMedico && !temVisbody) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("\n=========================================================\n");
        sb.append("⚠️ HIERARQUIA CRÍTICA DE INTERVENÇÃO (MÉDICA & VISBODY) ⚠️\n");
        sb.append("OS RELATÓRIOS ANEXADOS PREVALECEM SOBRE QUAISQUER OUTROS OBJETIVOS ESTÉTICOS.\n");

        if (temMedico) {
            sb.append("1. SEGURANÇA LOMBAR: Lesão crónica confirmada no atestado médico. Proibido compressão axial e flexão/extensão lombar sob carga.\n");
        }
        if (temVisbody) {
            sb.append("2. COMPOSIÇÃO CORPORAL & REABILITAÇÃO POSTURAL:\n");
            sb.append("   - Perfil sarcopénico / 'falso magro' (alta gordura, baixa MME): Priorizar hipertrofia metabólica e recomposição sem levar à falha.\n");
            sb.append("   - Atacar ativamente a anteversão pélvica e a protração dos ombros identificadas no scanner.\n");
        }
        sb.append("=========================================================\n");

        return sb.toString();
    }

    private String buildDiretrizPrescricaoVisbody(String reportVisbobyText) {
        if (reportVisbobyText == null || reportVisbobyText.isBlank()) return "";

        return """
                [DIRETRIZES TÉCNICAS DERIVADAS DO SCANNER VISBODY]
1. CORREÇÃO LOMBO-PÉLVICA (ANTEVERSÃO PÉLVICA DETETADA):
  - Proibido qualquer carga axial direta na coluna (ex: Agachamento Livre/Barra nas costas).
  - OBRIGATÓRIO incluir exercícios de ativação do Glúteo Máximo e Transverso do Abdómen no dia LOWER.
2. CORREÇÃO DA CINTURA ESCAPULAR E CERVICAL (PROTRAÇÃO DE OMBROS E CABEÇA PROJETADA):
  - No dia UPPER, priorizar a proporção 2:1 de Puxadas/Remadas (Cadeia Posterior) em relação aos exercícios de Peito (Cadeia Anterior).
  - Foco obrigatório em retratores da escápula (Rombóides e Trapézio Inferior) e rotadores externos (ex: Wall Slide (Ombro), Face Pull, Rotação Externa, Libertação e Ativação Escapular com Banda).
3. ADAPTAÇÃO JOELHO ESQUERDO (HIPEREXTENSÃO DETETADA):
  - Instrução obrigatória nas 'notas/details': "Manter um ligeiro flexo funcional (evitar o bloqueio/semiflexão do joelho no final do movimento)".
                """;
    }

    private String buildDiretrizAjusteMetabolicoVisbody(String reportVisbobyText) {
        if (reportVisbobyText == null || reportVisbobyText.isBlank()) return "";

        return """
                [SISTEMA DE PRESCRIÇÃO NUTRICIONAL DO VISBODY]
- A aluna apresenta BMR reduzido e perfil de baixa Massa Muscular Esquelética.
- A distribuição de macronutrientes do JSON de resposta DEVE priorizar o aporte proteico (mínimo 2.0g/kg a 2.2g/kg) para estimular a síntese proteica sem ultrapassar o gasto calórico total.
- Não prescrever défices calóricos agressivos; focar em RECOMPOSIÇÃO CORPORAL.
                """;
    }

    private String buildDiretrizPistasMentais(String reportVisbobyText) {
        if (reportVisbobyText == null || reportVisbobyText.isBlank()) return "";

        return """
                [REQUISITO CRÍTICO NOS CAMPOS 'details' E 'notas' DO JSON]
- Para exercícios do dia LOWER, o campo 'notas' DEVE conter explicitamente o aviso: "Manter retroversão pélvica consciente / sem hiperextensão lombar (VisBody: anteversão)".
- Para exercícios com membros inferiores, incluir a nota: "Evitar o bloqueio articular completo do joelho esquerdo (VisBody: hiperextensão)".
- Para exercícios do dia UPPER, o campo 'details' DEVE incluir: "Foco na depressão e retração escapular (VisBody: ombros enrolados)".
                """;
    }

    private String buildDiretrizFocoEspecial(boolean aplicaFocoGluteoExtremo, boolean isGluteFocus, TrainingProtocol protocol, Map<String, Map<String, List<String>>> dictComSub) {
        if (aplicaFocoGluteoExtremo) {
            return """
                    [FOCO PRIORITÁRIO EXTREMO: GLÚTEOS]
- O aluno pediu foco quase exclusivo em Glúteos.
- EXERCÍCIOS DISPONÍVEIS PARA ESTE FOCO: %s.
                    """.formatted(listarExerciciosGluteo(dictComSub));
        } else if (isGluteFocus) {
            return "[FOCO EM GLÚTEOS — dentro da metodologia do protocolo %s]\n".formatted(protocol.getLabel());
        }
        return "";
    }

    private String buildDiretrizAquecimento(boolean temPatologiaOuVisbody, String pathologyText) {
        return temPatologiaOuVisbody ?
                "[REGRA OBRIGATÓRIA DE AQUECIMENTO] O aluno TEM patologia ou alteração postural (\"%s\"). Order 1 deve ser um exercício da categoria REABILITAÇÃO ou MOBILIDADE do dicionário oficial abaixo, aplicado de forma transversal à cadeia cinética (ombro/escápula/cervical/torácica ou lombar/pelve/anca) ou como ativação preventiva.\n".formatted(pathologyText) :
                "[REGRA OBRIGATÓRIA DE AQUECIMENTO] Order 1 deve ser um exercício da categoria MOBILIDADE ou REABILITAÇÃO (ativação escapular, lombo-pélvica ou mobilidade articular) do dicionário oficial abaixo (nunca um nome fora do dicionário).\n";
    }

    private String buildDiretrizTreino(List<String> sequencia, String durationText, int volumeIdeal) {
        return "REGRAS DE DIVISÃO: " + String.join(" -> ", sequencia) + " | Duração: " + durationText + " | Volume: " + volumeIdeal + " ex/dia.";
    }

    private String buildDiretrizNomenclaturaDias(UserProfileRequest userRequest, List<String> sequencia) {
        StringBuilder listaDias = new StringBuilder();
        for (int i = 0; i < sequencia.size(); i++) {
            listaDias.append("   - Dia ").append(i + 1).append(" - ").append(sequencia.get(i)).append("\n");
        }
        return "REGRAS ESTRITAS DE DIVISÃO (FREQUÊNCIA %d DIAS):\n%s".formatted(userRequest.getFrequencyPerWeek(), listaDias.toString());
    }

    private String buildDiretrizCardioCore(int volumeIdeal) {
        return """
                [REGRA OBRIGATÓRIA: CARDIO EM DIAS COM BLOCO DE CORE]
- Dias de CORE exigem OBRIGATORIAMENTE %d exercícios de CARDIO do dicionário.
                """.formatted(CARDIO_OBRIGATORIO_POR_DIA_CORE);
    }

    private String buildDiretrizDicionario(Map<String, List<String>> dictionary) {
        StringBuilder sb = new StringBuilder("DICIONÁRIO OFICIAL DE EXERCÍCIOS:\n");
        for (Map.Entry<String, List<String>> entry : dictionary.entrySet()) {
            String normalizedKey = TrainingValidator.normalizeMuscleGroup(entry.getKey());
            sb.append("- ").append(normalizedKey).append(": ").append(String.join(", ", entry.getValue())).append("\n");
        }
        return sb.toString();
    }

    private String buildDiretrizRelatorioMedico(String medicalReportText, String pathologyText) {
        if (medicalReportText == null || medicalReportText.isBlank()) return "";
        return "[RELATÓRIO MÉDICO ANEXADO]\nPatologia declarada: %s\nConteúdo: %s\n".formatted(pathologyText, medicalReportText);
    }

    private String buildDiretrizRelatorioVisbody(String reportVisbobyText) {
        if (reportVisbobyText == null || reportVisbobyText.isBlank()) return "";

        String limpo = reportVisbobyText
                .replaceAll("(?s)```json\\s*", "")
                .replaceAll("(?s)```\\s*", "")
                .trim();

        return "\n[RELATÓRIO VISBODY / AVALIAÇÃO POSTURAL E BIOIMPEDÂNCIA ANEXADO]\nConteúdo:\n" + limpo + "\n";
    }

    private String buildDiretrizAlimentar(Macros macros) {
        StringBuilder dietTable = new StringBuilder("DIRETRIZES ALIMENTARES:\n");
        for (MealSuggestion m : macros.mealSuggestions()) {
            dietTable.append(String.format(Locale.US, "- %s (%s): %d kcal\n", m.name(), m.time(), (int) (macros.dailyCalories() * m.pctCalories())));
        }
        return dietTable.toString();
    }

    private List<String> gerarSequenciaDivisao(int frequencia, boolean isGluteFocus, boolean focoExtremo) {
        return SplitStrategy.selectStrategy(focoExtremo, isGluteFocus).getSplit(frequencia);
    }

    public String buildFeedbackDeErro(String erro, Set<String> nomesUsadosNoPlano, boolean permiteCustom,
                                      Map<String, List<String>> exerciseDictionary, Set<String> nomesAnteriores) {
        String sugestoesCatalogo = sugerirAlternativasDoDicionario(erro, exerciseDictionary, nomesUsadosNoPlano, nomesAnteriores);

        return """
                
                [CORREÇÃO OBRIGATÓRIA DA TENTATIVA ANTERIOR]
- Motivo da rejeição: %s
- REGRA CRÍTICA: Copia o nome EXATO de cada exercício letra por letra a partir do 'DICIONÁRIO OFICIAL DE EXERCÍCIOS' (incluindo parênteses se existirem). NÃO inventes sufixos como "(Slow)", "com Pausa" ou variações que não estejam escritas no dicionário.
                %s- Exercícios já usados nesta tentativa (não repetir no plano): %s
                Regenera o JSON completo corrigindo este erro.
                """.formatted(
                erro,
                sugestoesCatalogo.isBlank() ? "" : "- Sugestões válidas do dicionário relacionadas com o erro: " + sugestoesCatalogo + "\n",
                nomesUsadosNoPlano.isEmpty() ? "Nenhum" : String.join(", ", nomesUsadosNoPlano)
        );
    }

    private String sugerirAlternativasDoDicionario(String erro,
                                                   Map<String, List<String>> exerciseDictionary,
                                                   Set<String> nomesUsados,
                                                   Set<String> nomesAnteriores) {
        if (erro == null || exerciseDictionary == null || exerciseDictionary.isEmpty()) return "";

        String termoRejeitado = "";
        int aspa1 = erro.indexOf('"');
        int aspa2 = erro.indexOf('"', aspa1 + 1);
        if (aspa1 != -1 && aspa2 > aspa1) {
            termoRejeitado = stripAccentsAndNormalize(erro.substring(aspa1 + 1, aspa2));
        }
        if (termoRejeitado.isBlank()) return "";

        Set<String> palavras = Arrays.stream(termoRejeitado.split("[^a-z0-9]+"))
                .filter(p -> p.length() > 2)
                .collect(Collectors.toSet());

        return exerciseDictionary.values().stream()
                .flatMap(List::stream)
                .distinct()
                .filter(nome -> !nomesUsados.contains(nome) && !nomesAnteriores.contains(nome))
                .filter(nome -> {
                    String norm = stripAccentsAndNormalize(nome);
                    return palavras.stream().anyMatch(norm::contains);
                })
                .limit(8)
                .collect(Collectors.joining(", "));
    }
}