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
        return execute(command,fixture,PROPOSED_MICRO_EUR,()->simulator.generate(payload));
    }

    CoachSimulation.Selection gemini(UUID command,Fixture fixture) throws IOException {
        if(AUTHORIZED_MICRO_EUR<HOLD) throw new IOException("Real transport disabled");
        return execute(command,fixture,AUTHORIZED_MICRO_EUR,
            ()->CoachPilotHttps.dispatch(new Permit(command,fixture)));
    }

    // One-use capability. Only this runner can issue it, inside a reserved task.
    final class Permit {
        private final UUID command;
        private final Fixture fixture;
        private final AtomicBoolean consumed=new AtomicBoolean();
        private Permit(UUID command,Fixture fixture){this.command=command;this.fixture=fixture;}
        Fixture fixture(){return fixture;}
        void consume() throws IOException {
            if(!consumed.compareAndSet(false,true) || stopped.get() || Thread.currentThread().isInterrupted()
                    || !ledger.held(pilot,command,fixture)) throw new IOException("Invalid reservation");
        }
    }

    CoachSimulation.Selection simulateHttps(UUID command,Fixture fixture,CoachPilotHttps.MockExchange mock)
            throws IOException {
        java.util.Objects.requireNonNull(mock);
        return execute(command,fixture,PROPOSED_MICRO_EUR,
            ()->CoachPilotHttps.simulate(new Permit(command,fixture),mock));
    }

    private CoachSimulation.Selection execute(UUID command,Fixture fixture,int ceiling,Callable<byte[]> transport)
            throws IOException {
        var task=new FutureTask<>(()->{
            check();
            return decode(fixture,transport.call());
        });
        if(stopped.get() || !current.compareAndSet(null,task)) throw new IOException("Pilot unavailable");
        try {
            if(!ledger.reserve(pilot,command,fixture,ceiling)) throw new IOException("Reservation refused");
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
