package com.aneto.registo_horas_service.security;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.function.Function;

final class CoachSimulation {
    enum Intent { TODAY, EXERCISES, MEALS, PENDING, SUMMARY }
    record Request(UUID planId, Intent intent, int dayIndex) {}
    record View(String account, String version, List<String> facts) {
        View { facts = List.copyOf(facts); }
    }
    record Result(String mode, List<String> facts) {}
    record Selection(Intent code, List<Integer> indices, int outputTokens) {}
    interface Provider { Selection select(Intent intent, int size); }
    static final Provider SIMULATED = (intent, size) ->
        new Selection(intent, indices(size), size * 8);
    static List<Integer> indices(int size) {
        return java.util.stream.IntStream.range(0,size).boxed().toList();
    }
    record Limits(long global, long monthly, int daily, Instant expiry, int timeoutMs) {}
    static final class Conflict extends RuntimeException {}
    private final DataSource db;
    private final Clock clock;
    private final Limits limits;
    private final Provider provider;
    private final CoachPremium premium;
    private final Function<String,String> check;
    private final int hold;

    CoachSimulation(DataSource db, Clock clock, Limits limits, Provider provider) {
        this(db,clock,limits,provider,null,key -> "legacy");
    }

    CoachSimulation(DataSource db, Clock clock, Limits limits, Provider provider, CoachPremium premium,
                    Function<String,String> check) {
        this.check=Objects.requireNonNull(check);
        this.premium=premium;
        this.hold=premium==null ? 2000 : CoachPremium.MAX_COST;
        this.db=db;
        this.clock=clock;
        this.limits=limits;
        this.provider=provider;
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String permit(Function<String,String> check, String account) {
        try { return check.apply(account); }
        catch (org.springframework.dao.DataAccessException e) { return null; }
    }

    Result query(UUID command, Request request, Supplier<View> read) {
        View view = read.get();
        int size = view.facts().size();
        if (size > (request.intent()==Intent.MEALS ? 8 : 10)) throw new Conflict();
        String account = digest("COACH_SIM/"+view.account());
        String fingerprint = digest(request+"|"+view.version()+"|"+view.facts().stream()
            .map(CoachSimulation::digest).toList());
        String mode = "LOCAL";
        int input=premium==null ? (request.intent()==Intent.SUMMARY ? -1 : 0) : premium.input(request.intent(),account,view.facts());
        String revision = input>=0 ? permit(check,account) : null;
        Supplier<Boolean> allowed = () -> revision!=null && revision.equals(permit(check,account));
        if (revision!=null && size > 0 && limits.expiry()!=null && clock.instant().isBefore(limits.expiry())) {
            try {
                String status = reserve(account,command,fingerprint);
                if (status.equals("DONE")) mode="SIMULATED";
                if (status.equals("NEW")) mode=invoke(account,command,request.intent(),size,input,allowed);
            } catch (SQLException ignored) {
                // No provider on reservation failure. A failed settlement leaves the hold intact.
                mode="LOCAL";
            }
        }
        View current = read.get(); // Never trust a cached answer after a change or revocation.
        if (!view.equals(current)) throw new Conflict();
        if ("SIMULATED".equals(mode) && !allowed.get()) mode="LOCAL";
        if (request.intent()==Intent.SUMMARY && mode.equals("SIMULATED"))
            return new Result(mode,CoachPremium.summary(current.facts()));
        return new Result(mode,current.facts());
    }

    private String invoke(String account, UUID command, Intent intent, int size, int input, Supplier<Boolean> allowed) throws SQLException {
        var task = new FutureTask<>(() -> allowed.get() ? provider.select(intent,size) : null);
        Thread.startVirtualThread(task);
        int amount = hold;
        String state="UNKNOWN";
        try {
            Selection out=task.get(limits.timeoutMs(),TimeUnit.MILLISECONDS);
            if (out==null && !allowed.get()) {
                state="INVALID";
                amount=0;
            } else if (out!=null && out.outputTokens()>=0 && out.outputTokens()<=(premium==null ? 250 : CoachPremium.MAX_OUTPUT)) {
                amount=premium==null ? 20+4*size+4*out.outputTokens() : CoachPremium.cost(input,out.outputTokens());
                state=out.code()==intent && indices(size).equals(out.indices()) ? "DONE" : "INVALID";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | ExecutionException ignored) {
            // No retry. Keep the full reservation.
        } finally { task.cancel(true); }
        try (var c=db.getConnection(); var p=c.prepareStatement("""
            UPDATE coach_sim.requests SET state=?, amount=?
            WHERE account_key=? AND command=? AND state='HELD'
            """)) {
            p.setString(1,state);
            p.setInt(2,amount);
            p.setString(3,account);
            p.setObject(4,command);
            if (p.executeUpdate()!=1) throw new SQLException("Unresolved hold");
        }
        return state.equals("DONE") ? "SIMULATED" : "LOCAL";
    }

    private String reserve(String account, UUID command, String fingerprint) throws SQLException {
        try (var c=db.getConnection()) {
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setAutoCommit(false);
            try {
                // One short global lock for the DEV ledger, across all JVMs.
                try (var lock=c.createStatement()) {
                    lock.execute("SET LOCAL lock_timeout='1s'");
                    lock.execute("SELECT pg_advisory_xact_lock(93127, 2048)");
                }
                var now=clock.instant().atOffset(ZoneOffset.UTC);
                if (!now.toInstant().isBefore(limits.expiry())) return "LOCAL";
                try (var p=c.prepareStatement("""
                    SELECT fingerprint,state FROM coach_sim.requests WHERE account_key=? AND command=?
                    """)) {
                    p.setString(1,account);
                    p.setObject(2,command);
                    try (var r=p.executeQuery()) {
                        if (r.next()) {
                            if (!fingerprint.equals(r.getString(1))) throw new Conflict();
                            return r.getString(2);
                        }
                    }
                }
                var day=now.toLocalDate().atStartOfDay().atOffset(ZoneOffset.UTC);
                try (var p=c.prepareStatement("""
                    SELECT coalesce(sum(amount) FILTER (WHERE created_at>=?),0),
                      coalesce(sum(amount) FILTER (WHERE account_key=? AND created_at>=?),0),
                      count(*) FILTER (WHERE account_key=? AND created_at>=?),
                      count(*) FILTER (WHERE account_key=? AND state='HELD'),
                      count(*) FILTER (WHERE account_key=? AND created_at>=?)
                    FROM coach_sim.requests WHERE created_at>=? OR state='HELD'
                    """)) {
                    var month=day.withDayOfMonth(1);
                    p.setObject(1,month);
                    p.setString(2,account);
                    p.setObject(3,month);
                    p.setString(4,account);
                    p.setObject(5,day);
                    p.setString(6,account);
                    p.setString(7,account);
                    p.setObject(8,month);
                    p.setObject(9,month);
                    try (var r=p.executeQuery()) {
                        r.next();
                        if (r.getLong(1)+hold>limits.global() || r.getLong(2)+hold>limits.monthly()
                            || (premium!=null && r.getLong(5)>=90)
                            || r.getLong(3)>=limits.daily() || r.getLong(4)>0) return "LOCAL";
                    }
                }
                try (var p=c.prepareStatement("""
                    INSERT INTO coach_sim.requests(account_key,command,fingerprint,created_at,amount,state)
                    VALUES(?,?,?,?,?,'HELD')
                    """)) {
                    p.setString(1,account);
                    p.setObject(2,command);
                    p.setString(3,fingerprint);
                    p.setObject(4,now);
                    p.setInt(5,hold);
                    p.executeUpdate();
                }
                c.commit();
                return "NEW";
            } finally { c.rollback(); }
        }
    }
}
