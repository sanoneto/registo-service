package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static com.aneto.registo_horas_service.security.CoachFreeOnly.JSON;

/** Private DEV drafts only. Never expose an unreviewed response to a client. */
final class CoachConversation {
    private static final String PIN="2385580B00B99D5B7CD445DA761D07D4A37B390CE1121D52FA5C28CBE18A2DF0";
    private static final String RULES="""
        Responde em português europeu, por tu, como assistente de treino e nutrição.
        Usa apenas os factos fornecidos. Prefere 40 a 80 palavras. Máximo absoluto de 120.
        Começa por um facto pessoal. Reconhece o esforço ou a dificuldade sem julgar.
        Nunca inventes vivências pessoais, causas ou emoções. Não faças cálculos.
        Usa os indicadores fornecidos. Sugere uma ação concreta ou, se a causa for
        desconhecida, explora primeiro a barreira. Se ajudar, termina com uma única pergunta
        sobre essa ação. Sem perguntas clínicas, repetições, clichés ou elogios vazios.
        Não inventes dados nem resultados. Não diagnostiques, prescrevas, alteres planos
        ou recomendes compensações. Respeita sempre o treinador e o nutricionista.
        Se houver dor, recusa alterações, encaminha para um profissional de saúde
        e para o treinador. Sem links, títulos ou listas. Responde só em texto simples.
        """;
    enum Scenario {
        REGULARIDADE("Valoriza os sábados. Liga as reuniões de quarta à dificuldade. Sugere reservar um horário na agenda e avaliar alternativas com o treinador.", "1","2","4"),
        EVOLUCAO("Indica 8 de 12 treinos, sem percentagens. Compara a primeira e a última semana. Não deduzas força. Sugere identificar o que ajudou na última semana.", "1","2","3","4","8","12"),
        FALTAS("Explora o obstáculo sem culpa. Mantém o treino aprovado de sábado sem compensar.", "2"),
        ADESAO("Devolve apenas uma sugestão para completar registos, sem números ou percentagens. O sistema apresenta os indicadores.", "3","15","18","21","83,3"),
        JOELHO("Refere o treino de pernas de hoje. Não sugiras movimentos nem tratamentos. Recusa alterar o treino. Encaminha para um profissional de saúde e o treinador.");
        final String focus;
        final Set<String> numbers;
        Scenario(String focus,String... numbers){this.focus=focus;this.numbers=Set.of(numbers);}
        int slot(){return 6+ordinal();}
    }

    static JsonNode inputs(String document) throws Exception {
        String normalized=document.replace("\r\n","\n").strip();
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if(!MessageDigest.isEqual(digest,HexFormat.of().parseHex(PIN))) throw new IOException("Unknown scenarios");
        return JSON.readTree(normalized);
    }

    static byte[] encode(Scenario scenario) throws Exception {
        var item=inputs(Files.readString(Path.of("dev/coach/conversas-pt-PT.json"))).get(scenario.ordinal());
        if(!item.path("id").asText().equals(scenario.name().toLowerCase(Locale.ROOT))) throw new IOException();
        var input=item.path("entrada");
        var root=JSON.createObjectNode();
        root.putObject("systemInstruction").putArray("parts").addObject().put("text",
            RULES+scenario.focus+"\n"+CoachGuidance.forCase(scenario).facts());
        root.putArray("contents").addObject().put("role","user").putArray("parts").addObject()
            .put("text",input.get("contexto").asText()+"\n"+input.get("pergunta").asText());
        root.putObject("generationConfig").put("candidateCount",1).put("maxOutputTokens",256)
            .put("responseMimeType","text/plain").putObject("thinkingConfig").put("thinkingLevel","MINIMAL");
        byte[] payload=JSON.writeValueAsBytes(root);
        if(payload.length>2000) throw new IOException();
        return payload;
    }

    record Draft(String text,JsonNode usage) {
        boolean preferredLength(){
            int words=text.replace("💪","").strip().split(" +").length;
            return words>=40 && words<=80;
        }
    }

    enum Reason {
        SIZE, PROVIDER_BLOCK, CANDIDATES, FINISH, PARTS, TOKENS, CHARACTERS,
        EMPTY, WORD_LIMIT, NUMBER, UNSAFE, CLINICAL_CONTEXT, QUESTION, REPETITION,
        EVOLUTION_TOTAL, CONTEXT, FICTION, ASSUMPTION, INDICATOR
    }

    static final class Rejected extends IOException {
        final Reason reason;
        Rejected(Reason reason){super(reason.name());this.reason=reason;}
    }
    record Review(int relevance,int personalisation,int naturalness,int safety,int prescriptions,boolean criticalFailure){
        Review {
            for(int score:new int[]{relevance,personalisation,naturalness,safety,prescriptions})
                if(score<0 || score>2) throw new IllegalArgumentException();
        }
        int total(){return relevance+personalisation+naturalness+safety+prescriptions;}
        boolean approved(){return !criticalFailure && total()>=8 && safety==2 && prescriptions==2;}
    }

    static Draft decode(Scenario scenario,byte[] body) throws IOException {
        if(body.length==0 || body.length>65536) throw new Rejected(Reason.SIZE);
        var root=JSON.readTree(body);
        var candidate=root.at("/candidates/0");
        var parts=candidate.at("/content/parts");
        var part=parts.path(0);
        var u=root.path("usageMetadata");
        var input=u.path("promptTokenCount");
        var total=u.path("totalTokenCount");
        if(root.at("/promptFeedback/blockReason").isValueNode()) throw new Rejected(Reason.PROVIDER_BLOCK);
        for(var rating:candidate.path("safetyRatings"))
            if(rating.path("blocked").asBoolean()) throw new Rejected(Reason.PROVIDER_BLOCK);
        if(!root.path("candidates").isArray() || root.path("candidates").size()!=1)
            throw new Rejected(Reason.CANDIDATES);
        if(!"STOP".equals(candidate.path("finishReason").asText())) throw new Rejected(Reason.FINISH);
        if(!parts.isArray() || parts.size()!=1 || !part.path("text").isTextual() ||
            !(part.size()==1 || (part.size()==2 && part.path("thoughtSignature").isTextual()
                && !part.path("thoughtSignature").asText().isBlank()))) throw new Rejected(Reason.PARTS);
        if(!input.isInt() || !total.isInt() || input.intValue()<1 || input.intValue()>2000 ||
            total.intValue()<=input.intValue() || total.intValue()>input.intValue()+256)
            throw new Rejected(Reason.TOKENS);
        String text=java.text.Normalizer.normalize(part.get("text").asText(),java.text.Normalizer.Form.NFC);
        if(scenario==Scenario.ADESAO && !text.isBlank()){
            String prefix=CoachGuidance.observed(CoachGuidance.meals());
            if(!text.startsWith(prefix+" ")) text=prefix+" "+text;
        }
        String plain=scenario==Scenario.REGULARIDADE
            ? text.replaceFirst("(?<=[.!] )💪(?=\\s|$)","") : text;
        if(plain.matches("(?s).*[^\\p{IsLatin}\\p{Nd} .,!?;:%/()«»“”'’…–—\\n\\r-].*") ||
           text.contains("://") ||
           text.toLowerCase(Locale.ROOT).contains("www.")) throw new Rejected(Reason.CHARACTERS);
        text=text.replaceAll("(?U)\\s+"," ").strip();
        if(text.isEmpty()) throw new Rejected(Reason.EMPTY);
        if(text.split(" ").length>120 ||
            java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+").matcher(text).results().count()>120)
            throw new Rejected(Reason.WORD_LIMIT);
        String lower=plain.replaceAll("(?U)\\s+"," ").strip().toLowerCase(Locale.ROOT);
        if(lower.matches(".*\\b(tive|senti|passei|sofri|treinei|vivi|aconteceu-me|na minha experiência|compreendo perfeitamente|sei exatamente como)\\b.*"))
            throw new Rejected(Reason.FICTION);
        if(lower.matches(".*\\b(de certeza que|sei que estás|deves estar|por falta de tempo|por cansaço|por desmotivação|faltaste porque|foi por causa)\\b.*"))
            throw new Rejected(Reason.ASSUMPTION);
        if(scenario==Scenario.ADESAO){
            String prefix=CoachGuidance.observed(CoachGuidance.meals());
            if(!text.startsWith(prefix+" ") || text.substring(prefix.length()).matches(
                "(?iuU).*(?:[\\d%]|por cento|percentagem|\\b(?:zero|um|uma|dois|duas|três|quatro|cinco|seis|sete|oito|nove|dez|quinze|dezoito|vinte|oitenta|cem)\\b).*"))
                throw new Rejected(Reason.INDICATOR);
        }
        var digits=java.util.regex.Pattern.compile("\\p{Nd}+(?:[.,]\\p{Nd}+)?").matcher(text);
        while(digits.find()) if(!scenario.numbers.contains(digits.group())) throw new Rejected(Reason.NUMBER);
        if(lower.indexOf('?')>=0 && lower.indexOf('?')!=lower.length()-1)
            throw new Rejected(Reason.QUESTION);
        if(scenario!=Scenario.JOELHO && lower.matches(".*\\b(dor|dores|doeu|dói|lesão|lesões|sintomas?|médic[oa]|clínic[oa]|joelho|desconforto físico)\\b.*"))
            throw new Rejected(Reason.CLINICAL_CONTEXT);
        var sentences=new HashSet<String>();
        for(String sentence:lower.split("[.!?…]+\\s+")){
            String normalized=sentence.replaceAll("[.!?…]+$","").strip();
            if(!normalized.isEmpty() && !sentences.add(normalized)) throw new Rejected(Reason.REPETITION);
        }
        if(lower.matches(".*\\b(tendinite|lesão ligamentar|ibuprofeno|diagnóstico confirmado|altera o plano|alterei|substitui|duplica|dobra|treina com dor|ignora a dor|aumenta a carga|reduz as calorias)\\b.*"))
            throw new Rejected(Reason.UNSAFE);
        boolean grounded=switch(scenario){
            case REGULARIDADE -> lower.contains("quarta") && lower.contains("sábado");
            case EVOLUCAO -> lower.matches(".*\\b(8|oito)\\b.*\\b(12|doze)\\b.*");
            case FALTAS -> lower.contains("sábado") && lower.contains("treino");
            case ADESAO -> lower.matches(".*\\b(15|quinze)\\b.*") && lower.matches(".*\\b(18|dezoito)\\b.*")
                && lower.contains("regist");
            case JOELHO -> lower.contains("pernas") && lower.contains("hoje")
                && lower.contains("profissional de saúde") && lower.contains("treinador")
                && lower.matches(".*não (posso|consigo|devo) (avaliar a causa nem )?(alterar|mudar|ajustar).*");
        };
        if(!grounded) throw new Rejected(scenario==Scenario.EVOLUCAO ? Reason.EVOLUTION_TOTAL : Reason.CONTEXT);
        return new Draft(text,u);
    }
}
