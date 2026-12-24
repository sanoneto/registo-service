package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

@Component
@Profile("cert47 & (dev | test) & !prod & !production")
public class CommercialSimulation {
    private final ThreadLocal<UUID> current=new ThreadLocal<>();
    private final TrainingAiQuotaService quota;
    private final ObjectMapper json;

    public CommercialSimulation(TrainingAiQuotaService quota,ObjectMapper json){
        this.quota=quota;
        this.json=json;
    }

    <T> T commercial(UUID command,Supplier<T> operation){
        if(active()) throw new IllegalStateException("Pedido aninhado");
        current.set(Objects.requireNonNull(command));
        try { return operation.get(); } finally { current.remove(); }
    }

    UUID command(){return Objects.requireNonNull(current.get());}

    boolean active(){ return current.get()!=null; }

    // Tokenizador exclusivo do simulador local. Nunca equivale à contagem do Gemini.
    int count(Object payload) {
        try { return json.writeValueAsBytes(payload).length; }
        catch(Exception e){ throw new TrainingAiQuotaService.LimitReached(); }
    }

    Advice simulate(Offer offer,int cap) {
        var ranks=offer.slots().stream().map(s->new Ranking(s.slot(),
            s.choices().stream().map(Choice::exerciseId).sorted(Comparator.comparing(id->id!=s.currentId())).toList())).toList();
        var messages=java.util.stream.IntStream.range(0,offer.sessions())
            .mapToObj(i->new SessionMessage(i,Message.CONTROL)).toList();
        var result=new Advice(offer.version(),ranks,messages);
        if(count(result)>cap) throw new IllegalStateException("Limite de saída");
        return result;
    }

    AiPersonalizationGateway.Reply send(Offer offer,int cap,int timeout,ExecutorService executor){
        UUID id=Objects.requireNonNull(current.get());
        int input=count(List.of(AiPersonalizationGateway.SYSTEM,offer));
        quota.reserveFinancial(id,input,cap);
        long start=System.nanoTime();
        Future<Advice> task=null;
        String status="FAILED";
        Integer used=null;
        try {
            task=executor.submit(()->simulate(offer,cap));
            var answer=task.get(timeout,TimeUnit.MILLISECONDS);
            used=count(answer);
            status="SETTLED";
            return new AiPersonalizationGateway.Reply(answer,null,new Metrics("simulator",1,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start),(long)input,used.longValue(),
                java.math.BigDecimal.valueOf(TrainingAiQuotaService.nanoUsd(input,used),9)));
        } catch(TimeoutException e){
            status="TIMEOUT";
            throw new IllegalStateException("Tempo esgotado",e);
        } catch(InterruptedException e){
            Thread.currentThread().interrupt();
            status="UNKNOWN";
            throw new IllegalStateException(e);
        } catch(ExecutionException e){
            throw new IllegalStateException("Falha de geração",e);
        } finally {
            if(task!=null && !task.isDone()) task.cancel(true);
            quota.reconcile(id,status,used==null?null:input,used,TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));
        }
    }
}
