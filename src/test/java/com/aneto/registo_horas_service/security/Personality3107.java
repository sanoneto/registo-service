package com.aneto.registo_horas_service.security;

import java.util.List;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/** Offline synthetic trial. No provider-controlled numbers, formatting or emoji. */
final class Personality3107 {
    private Personality3107(){}
    static final List<Integer> PENDING=List.of(41,42,43,44,45,56,57,59,60);
    private static final String STYLE=
        "DEMO. Português europeu, trata por tu. Sê próximo, profissional, motivador. Até 80 palavras. "
        +"Só factos dados. Sem números ou emojis. Não alteres prescrições nem dês conselhos clínicos. "
        +"Perante sintomas, remete para profissionais. ";
    private static final String DRAFT=
        "Devolve só o rascunho pedido, na primeira pessoa. Respeita o tom e a edição pedidos.";
    private static final String SUPPORT=
        "Acolhe sem julgar. Celebra conquistas reais. Sugere um pequeno passo mensurável ligado à dificuldade. No máximo uma pergunta.";
    static String prompt(int id,String context,String question){
        if(!PENDING.contains(id))throw new IllegalArgumentException();
        boolean writing=List.of(42,43,44,45,60).contains(id);
        String result=STYLE+(writing?DRAFT:SUPPORT)+"\nContexto: "+context+"\nPedido: "+question;
        if(result.getBytes(StandardCharsets.UTF_8).length>600)throw new IllegalStateException("Prompt size");
        return result;
    }

    // Only local, verified counts may supply a metric. Never infer one from narrative.
    record Attendance(int completed,int scheduled){
        Attendance {
            if(scheduled<=0||completed<0||completed>scheduled)throw new IllegalArgumentException();
        }
        String line(){
            String pct=BigDecimal.valueOf(completed).movePointRight(2)
                .divide(BigDecimal.valueOf(scheduled),1,RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.',',');
            return "Treinos concluídos: "+completed+" de "+scheduled+" ("+pct+"%)."
                +(completed==scheduled?" 💪":"");
        }
    }
    static String forReview(Trial3104.Review review,Attendance local){
        if(review.code()!=Trial3104.Code.QUARANTINE)return review.visible();
        String text=review.quarantine().orElseThrow();
        if(local==null)return text;
        String combined=local.line()+"\n"+text;
        return combined.split("\\s+").length<=80&&combined.length()<=700?combined:text;
    }
}
