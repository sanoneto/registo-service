package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;

/** Offline DEV contract only. No Spring bean, credentials, HTTP sender or user input. */
final class CoachGeminiPilot {
    static final URI ENDPOINT=URI.create(
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent");
    static final int AUTHORIZED_MICRO_EUR=0;
    static final int PROPOSED_MICRO_EUR=25_000;
    // Conservative scenario only: two simulated micro-EUR per micro-USD.
    static final int HOLD=2*CoachPremium.MAX_COST;
    private static final ObjectMapper JSON=new ObjectMapper()
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    record Occurrence(int id,String exercise) {}

    enum Fixture {
        SINGLE("Mobilidade"),
        PAIR("Aquecimento, caminhada"),
        SHORT("Remada, flexão, prancha"),
        LEGS("Agachamento, passada, ponte, gémeos"),
        REPEATS("Marcha, corrida, marcha, corrida, marcha"),
        CORE("Respiração, ponte, prancha, prancha lateral, extensão, rotação"),
        CIRCUIT("Marcha, agachamento, remada, marcha, flexão, ponte, retorno à calma"),
        SIDES("Passada E, passada D, apoio E, apoio D, remada E, remada D, ponte, pausa"),
        INTERVALS("Aquecimento, A1, B1, A2, B2, A3, B3, A4, recuperação"),
        FULL("Marcha, mobilidade, agachamento, remada, flexão, passada, ponte, prancha, caminhada, alongamento");
        final int count;
        final java.util.List<Occurrence> occurrences;
        Fixture(String exercises){
            var names=exercises.split(", ");
            count=names.length;
            occurrences=java.util.stream.IntStream.range(0,count)
                .mapToObj(i->new Occurrence(i,names[i])).toList();
        }
    }

    interface Simulator {
        byte[] generate(byte[] request) throws IOException;
    }
    private final Simulator simulator;
    private final AtomicInteger remaining;
    private final AtomicInteger attempts=new AtomicInteger();

    CoachGeminiPilot(Simulator simulator, int simulatedMicroEur) {
        if(simulatedMicroEur<0 || simulatedMicroEur>PROPOSED_MICRO_EUR)
            throw new IllegalArgumentException("Invalid simulation budget");
        this.simulator=java.util.Objects.requireNonNull(simulator);
        remaining=new AtomicInteger(simulatedMicroEur);
    }

    int remainingSimulation(){return remaining.get();}

    static byte[] encode(Fixture fixture) throws IOException {
        var root=JSON.createObjectNode();
        root.putArray("contents").addObject().put("role","user").putArray("parts").addObject()
            .put("text","Synthetic [id,exercise] pairs. Return only a JSON array of integer IDs in input order. "
                +"Each ID occurs once. Never merge equal names. Count: "+fixture.count+". Items: "
                +JSON.writeValueAsString(fixture.occurrences.stream()
                    .map(item->java.util.List.of(item.id(),item.exercise())).toList()));
        var config=root.putObject("generationConfig").put("candidateCount",1)
            .put("maxOutputTokens",256).put("responseMimeType","application/json");
        config.putObject("thinkingConfig").put("thinkingLevel","MINIMAL");
        config.putObject("responseSchema").put("type","ARRAY").putObject("items").put("type","INTEGER");
        byte[] payload=JSON.writeValueAsBytes(root);
        if(payload.length>768) throw new IOException("Oversized fixture");
        return payload;
    }

    // One reservation, no retries. An uncertain or invalid result consumes the whole simulated hold.
    CoachSimulation.Selection simulate(Fixture fixture) throws IOException {
        byte[] body=encode(fixture);
        if(attempts.getAndUpdate(n -> Math.min(10,n+1))>=10)
            throw new IllegalStateException("Simulation exhausted");
        if(remaining.getAndUpdate(n -> n>=HOLD ? n-HOLD : n)<HOLD)
            throw new IllegalStateException("Simulation budget exhausted");
        var result=decode(fixture,simulator.generate(body));
        remaining.addAndGet(HOLD-result.cost());
        return result.selection();
    }

    record Receipt(CoachSimulation.Selection selection,int cost) {}

    static Receipt decode(Fixture fixture,byte[] bytes) throws IOException {
        if(bytes==null || bytes.length>65536) throw new IOException("Invalid response size");
        var root=JSON.readTree(bytes);
        var candidate=root.at("/candidates/0");
        var parts=candidate.at("/content/parts");
        var text=parts.at("/0/text");
        var input=root.at("/usageMetadata/promptTokenCount");
        var total=root.at("/usageMetadata/totalTokenCount");
        if(root.path("candidates").size()!=1 || !"STOP".equals(candidate.path("finishReason").asText())
                || !parts.isArray() || parts.size()!=1 || !text.isTextual() || parts.get(0).size()!=1
                || !input.isInt() || !total.isInt() || input.intValue()<1 || input.intValue()>CoachPremium.MAX_INPUT
                || total.intValue()<=input.intValue() || total.intValue()>input.intValue()+256)
            throw new IOException("Invalid candidate or usage");
        var indices=fixture.occurrences.stream().map(Occurrence::id).toList();
        if(!JSON.valueToTree(indices).equals(JSON.readTree(text.textValue())))
            throw new IOException("Unexpected selection");
        int output=total.intValue()-input.intValue();
        return new Receipt(new CoachSimulation.Selection(CoachSimulation.Intent.SUMMARY,indices,output),
            2*CoachPremium.cost(input.intValue(),output));
    }
}
