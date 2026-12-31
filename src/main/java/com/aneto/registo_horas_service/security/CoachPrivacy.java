package com.aneto.registo_horas_service.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.*;
import java.util.UUID;

final class CoachPrivacy {
    static final String NOTICE = "summary-local-v1";
    record Status(String notice, String revision, boolean eligible, boolean granted,
                  boolean active, int retentionDays) {}
    private record Event(long revision, String notice, boolean granted, UUID proof, OffsetDateTime time) {}
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final int days;

    CoachPrivacy(DataSource source, Clock clock, int days) {
        if (days < 32 || days > 90) throw new IllegalArgumentException("Invalid DEV retention");
        this.days = days;
        this.clock = clock;
        db = new JdbcTemplate(source);
        db.setQueryTimeout(2);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        transaction.setTimeout(3);
    }

    private OffsetDateTime now() { return clock.instant().atOffset(ZoneOffset.UTC); }
    private String notice() { return NOTICE + "-" + days; }

    private UUID proof(String key, OffsetDateTime at) {
        return db.query("SELECT proof_id FROM coach_local.adult WHERE account_key=? AND verified_until>?",
            rs -> rs.next() ? rs.getObject(1,UUID.class) : null, key, at);
    }

    Status status(String key) {
        var at = now();
        var proof = proof(key, at);
        Event last = db.query("""
            SELECT revision, notice, granted, proof_id, recorded_at FROM coach_local.privacy_event
            WHERE account_key=? ORDER BY revision DESC LIMIT 1
            """, rs -> rs.next() ? new Event(rs.getLong(1), rs.getString(2), rs.getBoolean(3),
                rs.getObject(4,UUID.class), rs.getObject(5,OffsetDateTime.class)) : null, key);
        boolean granted = last != null && last.granted();
        boolean active = granted && proof != null && proof.equals(last.proof())
            && notice().equals(last.notice()) && last.time().isAfter(at.minusDays(days));
        return new Status(notice(), last == null ? "0" : Long.toString(last.revision()),
            proof != null, granted, active, days);
    }

    // Bind each request to a specific decision, including across withdrawal and re-grant.
    String permit(String key) {
        var state = status(key);
        return state.active() ? state.revision() : null;
    }

    private void lock() {
        db.queryForObject("SELECT id FROM coach_local.privacy_lock WHERE id=1 FOR UPDATE", Integer.class);
    }

    Status decide(String key, boolean grant, String notice, String revision) {
        return transaction.execute(tx -> {
            lock();
            var before = status(key);
            if (grant && (!before.eligible() || !before.notice().equals(notice)
                    || !before.revision().equals(revision))) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
            if (grant ? before.active() : !before.granted()) return before;
            var at = now();
            UUID proof = grant ? proof(key, at) : null;
            if (grant && proof == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
            db.update("""
                INSERT INTO coach_local.privacy_event(account_key,notice,granted,proof_id,recorded_at)
                VALUES (?,?,?,?,?)
                """, key, notice(), grant, proof, at);
            return status(key);
        });
    }

    void purge() {
        // Older DEV databases do not have V56 yet. Never create objects on startup.
        if (!Boolean.TRUE.equals(db.queryForObject(
                "SELECT to_regnamespace('coach_local') IS NOT NULL", Boolean.class))) return;
        transaction.executeWithoutResult(tx -> {
            lock();
            var at = now();
            var cutoff = at.minusDays(days);
            db.update("DELETE FROM coach_local.privacy_event WHERE recorded_at<=?", cutoff);
            db.update("DELETE FROM coach_local.adult WHERE verified_until<=?", at);
        });
    }
}
