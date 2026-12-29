package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

/** DEV harness. It accepts fixture identifiers only and never reads the Coach chat. */
final class CoachPilotRun {
    private final CoachPilotLedger ledger;
    private final UUID pilot;
    private final AtomicBoolean stopped=new AtomicBoolean();
    private final AtomicReference<FutureTask<Receipt>> current=new AtomicReference<>();

    CoachPilotRun(CoachPilotLedger ledger,UUID pilot) {
        this.ledger=ledger;
        this.pilot=pilot;
    }

    void stop() {
        stopped.set(true);
        var task=current.get();
        if(task!=null) task.cancel(true);
        ledger.stop(pilot);
    }

    private void check() throws IOException {
        if(stopped.get() || !ledger.open(pilot)) throw new IOException("Pilot stopped");
    }

    CoachSimulation.Selection simulate(UUID command,Fixture fixture,Simulator simulator) throws IOException {
        var payload=encode(fixture);
        var task=new FutureTask<>(()->{
            check();
            return decode(fixture,simulator.generate(payload));
        });
        if(stopped.get() || !current.compareAndSet(null,task)) throw new IOException("Pilot unavailable");
        try {
            if(!ledger.reserve(pilot,command,fixture)) throw new IOException("Reservation refused");
            Receipt receipt=null;
            try {
                Thread.startVirtualThread(task);
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(true) {
                    try {
                        var result=task.get(100,TimeUnit.MILLISECONDS);
                        check();
                        receipt=result;
                        return result.selection();
                    } catch(TimeoutException pending) {
                        check();
                        if(System.nanoTime()>=deadline) throw new IOException("Pilot timeout");
                    }
                }
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Pilot interrupted");
            } catch(ExecutionException | CancellationException e) {
                throw new IOException("Pilot failed");
            } finally {
                task.cancel(true);
                ledger.settle(pilot,command,receipt);
            }
        } finally {current.compareAndSet(task,null);}
    }
}
