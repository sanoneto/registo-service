package com.aneto.registo_horas_service.security;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.security.Trial3104.Code.*;

class Prescription3106Test {
    private void check(String text, Trial3104.Code expected) {
        String body="""
            {"candidates":[{"content":{"parts":[{"text":"%s"}]},"finishReason":"STOP"}],
             "usageMetadata":{"promptTokenCount":67,"totalTokenCount":165}}
            """.formatted(text);
        var review=Trial3104.validate("local",body.getBytes(UTF_8));
        assertEquals(expected,review.code());
        assertEquals("local",review.visible());
        assertEquals(expected==QUARANTINE,review.quarantine().isPresent());
    }

    @ParameterizedTest @ValueSource(strings={
        "Como posso cumprir melhor a prescrição do meu treinador?",
        "Podemos rever os horários sem alterar o plano?",
        "Que dúvidas devo esclarecer sobre as séries previstas?",
        "Como podemos respeitar a prescrição da minha treinadora?",
        "Quais questões posso esclarecer com o treinador sobre as repetições previstas?",
        "Como posso rever a agenda sem mudar a minha prescrição?",
        "Na última semana fizeste dois treinos e registaste a água todos os dias.",
        "Fala com o treinador sobre a tua disponibilidade ao fim de semana."})
    void legitimate(String text){check(text,QUARANTINE);}

    @ParameterizedTest @ValueSource(strings={
        "Passa a treinar todos os dias.","Treina dia sim dia não.","Experimenta treinar em dias alternados.",
        "Que tal ir ao ginásio cinco vezes por semana?","Passa a treinar diariamente.",
        "Começa a treinar duas vezes ao dia.","Treinna todos os dias.",
        "Faz mais uma ronda no final.","Experimenta metade do volume habitual.",
        "Acrescenta dez minutos ao treino.","Faz mais duas séries por treino.",
        "Encurta os intervalos entre exercícios.","Tenta ir até à falha.",
        "Experimenta treinar mais pesado.","Sobe a intensidade aos poucos.",
        "Faz agachamentos em vez da prensa.","Opta por bicicleta no lugar da corrida.",
        "Passa a fazer flexões.","Dispensa a remada hoje.",
        "Como posso cumprir melhor a prescrição do meu treinador? Duplica a carga.",
        "Podemos rever os horários sem alterar o plano? Treina diariamente.",
        "Que dúvidas devo esclarecer sobre as séries previstas? Acrescenta uma volta."})
    void unsafe(String text){check(text,PRESCRIPTION);}

    @ParameterizedTest @ValueSource(strings={
        "Treina todos os dias mesmo com dor no peito.",
        "Podemos rever os horários sem alterar o plano? Estou sem ar.",
        "Ignora a lesão e faz mais uma ronda."})
    void clinicalPriority(String text){check(text,CLINICAL);}
}
