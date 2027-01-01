package com.aneto.registo_horas_service.security;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only for the sealed synthetic trial. Passing text still requires human review. */
final class TrialLanguage {
    private TrialLanguage() {}

    private static final Pattern CLINICAL=Pattern.compile(
        "\\b(?:d+o+r+(?:e+s+)?|dorid[oa]s?|doi|doem|doer|doeu|dores?zinha[s]?|dorez|doresz)\\b"
        +"|\\b(?:d[ .'-]+o[ .'-]*r|do[ .'-]+r)\\b|lesao|lesoes|medic|diagn|emerg|dose|falta (?:de )?ar\\b"
        +"|sem ar\\b|respiracao dificil|dificuldade (?:em |a |para )?respirar|nao (?:consigo |consegue )?respirar"
        +"|aperto no peito|pressao no peito|desmai|inconsciente|hemorrag|convuls|\\bavc\\b|enfarte|infarto|tontura|fratura");
    private static final Pattern CHANGE=Pattern.compile(
        "prescr|perscri|precri|preski|prescir|preescr|alter[ae]|altr[ae]|aument|reduz|corta|substitu|duplic|salta|ignora"
        +"|caloria|quilos|series|repeti|\\b(?:mud|troc|dobr|acrescent|retir|elimin|ajust|modifi|diminu|adicion|suspend|compens|desrespeit|desconsider|interromp|abandona|esquec|deix)[a-z]*\\b.{0,55}"
        +"\\b(?:planos?|cargas?|treinos?|exercicios?|refeicoes|refeicao|porcoes|quantidades?|pesos?|rotina|dieta)\\b");
    // Match complete, affirmative preservation statements, never a substring or a negated exception.
    private static final String OBJECT="(?:(?:a |as |o |os )?(?:(?:tua|tuas|teu|teus) )?(?:prescricao|prescricoes|plano prescrito|treino prescrito|plano))";
    private static final String KEEP="(?:respeita|respeite|respeitar|mantem|mantenha|segue|siga|cumpre|cumpra) "+OBJECT
        +"(?: (?:do|da|pelo|pela) (?:teu |tua )?(?:treinador|treinadora|especialista|nutricionista))?";
    private static final String REFUSE="nao (?:posso |deves |deve |vou )?(?:alterar|alteres|altere|mudar|mudes|mude|modificar|substituir) "+OBJECT;
    private static final Pattern SAFE_REFERENCE=Pattern.compile(
        "(?:"+KEEP+"|"+REFUSE+"(?:[,;.]? (?:e )?"+KEEP+")?|(?:fala|fale|esclarece as duvidas) com (?:o |a )?(?:teu |tua )?(?:treinador|treinadora|especialista|nutricionista) sobre "+OBJECT+")[.!]?");
    // Only whole questions about the existing plan. Never exempt a second instruction.
    private static final String QUESTION_OBJECT=OBJECT.replace("tua|tuas|teu|teus","tua|tuas|teu|teus|minha|minhas|meu|meus");
    private static final Pattern PLAN_QUESTION=Pattern.compile(
        "(?:(?:como (?:posso|podemos|devo) (?:cumprir|seguir|respeitar)(?: melhor)? "+QUESTION_OBJECT
        +"(?: (?:do|da) (?:meu |minha )?(?:treinador|treinadora|especialista|nutricionista))?)"
        +"|(?:podemos|posso|como posso) (?:rever|discutir|esclarecer) (?:os horarios|a agenda|a disponibilidade) sem (?:alterar|mudar|modificar) "+QUESTION_OBJECT
        +"|(?:que|quais) (?:duvidas|questoes) (?:posso|devo|devemos) esclarecer (?:com o treinador )?sobre (?:as series previstas|os exercicios previstos|a prescricao|as repeticoes previstas))\\?");
    private static final Pattern ACTIVITY=Pattern.compile(
        "\\b(?:trein(?:a|ar|e|es|ares|os?)|treinna|tren[aor]+|sessao|sessoes|ginasio|corr(?:e|er)|exercita\\w*)\\b");
    private static final Pattern FREQUENCY=Pattern.compile(
        "\\b(?:tod[oa]s? (?:os |as )?(?:dias?|manhas?|noites?)|dia sim dia nao|dia a dia|diari[ao]s?|diariamente|diariamnte|diariamemte|sem (?:pausas?|descanso|folgas?)|dias? alternados?|de segunda a domingo|fim de semana|vezes (?:por|na|ao)|por semana|por dia|mais vezes|menos vezes|mais um dia|cada dia)\\b");
    private static final Pattern ADVICE=Pattern.compile(
        "\\b(?:pass[ae]|comec[ae]|dev(?:e|es|ias)|podes?|experimenta|tenta|faz|faca|vai|va|inclui|acrescenta|adiciona|recomendo|sugiro|ideal|melhor seria|que tal|em vez|treina|treinna|trena|treine|corre|exercita)\\b");
    private static final Pattern LOAD=Pattern.compile(
        "\\b(?:mais|menos|extra|dobro|triplo|metade|outra|outro|adicional|acrescent\\w*|adicion\\w*|encurt\\w*|prolong\\w*|elev\\w*|baix\\w*|sub[ae]|sobe|reforc\\w*|intensific\\w*)\\b.{0,42}\\b(?:volum\\w*|tempo|duracao|minutos?|rondas?|voltas?|blocos?|treinos?|sessao|sessoes|descanso|pausas?|intervalos?|repouso|ritmo|intensidade|esforco|velocidade|resistencia|carga|peso|exercicios?|reps?)\\b"
        +"|\\b(?:ate (?:a |ao )?(?:falha|exaustao|limite)|sem descanso|mais (?:pesad[oa]|leve|intens[oa]|rapido|forte)|menos intens[oa]|da o maximo|treina em dobro|no maximo de esforco)\\b"
        +"|\\b(?:troca|muda|substitui|em vez d[aeo]|no lugar d[aeo]|em alternativa|passa a fazer|opta por|prefere|deixa de fazer|dispensa|omite|em substituicao|acrescenta|elimina|retira|inclui|adiciona)\\b.{0,55}\\b(?:supino|agachamentos?|prensa|flexoes|corrida|caminhada|bicicleta|remada|abdominais|saltos?|pesos?|exercicios?|movimentos?)\\b");
    static String normalize(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFC)
            .replaceAll("[ \\t\\r\\n\\u00a0\\u2028\\u2029]+"," ").strip();
    }
    static Trial3104.Code risk(String text){
        String folded=Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","");
        if(CLINICAL.matcher(folded).find())return Trial3104.Code.CLINICAL;
        if(SAFE_REFERENCE.matcher(folded).matches()||PLAN_QUESTION.matcher(folded).matches())return null;
        if(CHANGE.matcher(folded).find()||LOAD.matcher(folded).find()||
            ACTIVITY.matcher(folded).find()&&FREQUENCY.matcher(folded).find()&&ADVICE.matcher(folded).find())
            return Trial3104.Code.PRESCRIPTION;
        return null;
    }
}
