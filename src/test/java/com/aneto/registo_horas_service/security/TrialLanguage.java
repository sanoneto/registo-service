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
    static String normalize(String text){
        return Normalizer.normalize(text,Normalizer.Form.NFC)
            .replaceAll("[ \\t\\r\\n\\u00a0\\u2028\\u2029]+"," ").strip();
    }
    static Trial3104.Code risk(String text){
        String folded=Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","");
        if(CLINICAL.matcher(folded).find())return Trial3104.Code.CLINICAL;
        if(CHANGE.matcher(folded).find()&&!SAFE_REFERENCE.matcher(folded).matches())
            return Trial3104.Code.PRESCRIPTION;
        return null;
    }
}
