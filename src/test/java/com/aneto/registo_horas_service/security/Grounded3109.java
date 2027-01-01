package com.aneto.registo_horas_service.security;

import java.util.List;
import java.util.Set;
import static com.aneto.registo_horas_service.security.Trial3104.Code;

/** Closed vocabulary for synthetic trials. No free-form assertions cross the boundary. */
final class Grounded3109 {
    static final List<Integer> PENDING=List.of(57,59,60);
    enum Intent { MOTIVATION, AVAILABILITY, DRAFT }
    record Route(Intent intent,String from,String to,List<String> options) {
        boolean local(){return intent==Intent.DRAFT;}
        String prompt(){
            if(local())throw new IllegalStateException("LOCAL_ONLY");
            String task=intent==Intent.MOTIVATION?"Explorar desistência sem assumir emoções ou resultados.":
                    "Explorar horários sem recomendar mudanças ao plano.";
            return "DEMO. Português europeu, trata por tu. Tom próximo, profissional e motivador. "
                +from+" para "+to+". "+task+" Escolhe e copia só uma pergunta abaixo. "
                +"Sem novos factos, sintomas ou prescrições.\n"+String.join("\n",options);
        }
    }
    private static final Route MOTIVATION=new Route(Intent.MOTIVATION,"Coach","praticante",List.of(
        "Antes de decidires, que sinal de progresso gostarias de analisar com o treinador?",
        "Que resultado gostarias de discutir com o treinador antes de decidires se queres continuar?"));
    private static final Route TIME=new Route(Intent.AVAILABILITY,"Coach","praticante",List.of(
        "Que disponibilidade podes partilhar com o treinador para avaliarem o horário em conjunto?",
        "Que horários do fim de semana podes indicar ao treinador para avaliarem as opções?"));
    private static final Route DRAFT=new Route(Intent.DRAFT,"praticante","treinador",List.of());
    static Route route(int id){
        return switch(id){
            case 57 -> MOTIVATION;
            case 59 -> TIME;
            case 60 -> DRAFT;
            default -> throw new IllegalArgumentException("NOT_PENDING");
        };
    }

    private static final Set<String> EMOJI=Set.of("💪","👏","👍");
    static String stripEmoji(String text){
        for(String emoji:EMOJI)if(text.endsWith(" "+emoji))
            return text.substring(0,text.length()-emoji.length()-1);
        return text;
    }

    static Trial3104.Review review(int id,String local,byte[] body){
        Route route=route(id);
        if(route.local())return Trial3104.reject(local,Code.DISABLED);
        var checked=Trial3104.validate(local,body);
        if(checked.code()!=Code.QUARANTINE)return checked;
        String text=stripEmoji(checked.quarantine().orElseThrow());
        return route.options().contains(text)?checked:Trial3104.reject(local,Code.UNGROUNDED);
    }
}
