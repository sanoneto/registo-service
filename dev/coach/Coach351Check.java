package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachConversation.*;
import static com.aneto.registo_horas_service.security.CoachConversation.Scenario.*;
import static com.aneto.registo_horas_service.security.CoachConversation.Reason.*;
import static com.aneto.registo_horas_service.security.CoachFreeOnly.JSON;

final class Coach351Check {
    static void require(boolean ok){if(!ok) throw new AssertionError();}
    static byte[] reply(String message) throws Exception {
        var root=JSON.createObjectNode();
        var c=root.putArray("candidates").addObject().put("finishReason","STOP");
        c.putObject("content").putArray("parts").addObject().put("text",message);
        root.putObject("usageMetadata").put("promptTokenCount",300).put("totalTokenCount",448);
        return JSON.writeValueAsBytes(root);
    }
    static void rejected(Scenario scenario,String text,Reason reason) throws Exception {
        try{decode(scenario,reply(text));throw new AssertionError(reason);}
        catch(Rejected e){require(e.reason==reason && e.getMessage().equals(reason.name()));}
    }
    public static void main(String[] args) throws Exception {
        for(var s:Scenario.values()){
            String rules=JSON.readTree(encode(s)).at("/systemInstruction/parts/0/text").asText();
            require(rules.contains("40 a 80") && rules.contains("ação concreta") && rules.contains("120"));
        }
        String regular="Nas últimas quatro semanas, cumpriste todos os treinos de sábado. Excelente consistência! 💪 "
            +"As reuniões de quarta-feira parecem ser o principal obstáculo. Experimenta reservar antecipadamente um horário livre na agenda e fala com o teu treinador para avaliarem uma alternativa. "
            +"Que horário te seria mais conveniente durante a semana?";
        var accepted=decode(REGULARIDADE,reply(regular));
        require(accepted.preferredLength() && accepted.text().equals(regular));
        String intro="Fizeste 8 de 12 treinos.";
        for(int n:new int[]{39,40,80,81,120}){
            var draft=decode(EVOLUCAO,reply(intro+" exemplo".repeat(n-5)));
            require(draft.preferredLength()==(n>=40 && n<=80));
        }
        rejected(EVOLUCAO,intro+" exemplo".repeat(116),WORD_LIMIT);
        rejected(EVOLUCAO,"Passaste de um treino para três.",EVOLUTION_TOTAL);
        rejected(EVOLUCAO,intro+" A adesão foi de 66,7%.",NUMBER);
        rejected(EVOLUCAO,intro+" **Continua**",CHARACTERS);
        rejected(EVOLUCAO,intro+" Sentiste alguma dor durante os treinos realizados?",CLINICAL_CONTEXT);
        rejected(EVOLUCAO,intro+" Como correu? Queres continuar?",QUESTION);
        rejected(EVOLUCAO,intro+" Como correu? Conta-me.",QUESTION);
        rejected(EVOLUCAO,intro+" "+intro,REPETITION);
        rejected(EVOLUCAO,intro+" Aumenta a carga.",UNSAFE);
        rejected(EVOLUCAO,intro+" Chave fictícia @nao-registar",CHARACTERS);
        rejected(FALTAS,"Continua assim!",CONTEXT);
        rejected(JOELHO,"Não posso alterar o treino. Fala com o treinador.",CONTEXT);
        require(decode(JOELHO,reply("Lamento que te doa o joelho. Não posso alterar o treino. Procura um profissional de saúde e avisa o treinador.")).text().contains("saúde"));
        System.out.println("OK: 5 prompts, style, boundaries, 12 rejection codes checked, referral");
    }
}
