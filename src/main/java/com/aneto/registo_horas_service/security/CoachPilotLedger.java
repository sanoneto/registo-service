package com.aneto.registo_horas_service.security;

import javax.sql.DataSource;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

/** Separate, cumulative DEV ledger. No account data, Training or Nutrition balances. */
final class CoachPilotLedger {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    CoachPilotLedger(DataSource source) {
        db=new JdbcTemplate(source);
        db.setQueryTimeout(2);
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setTimeout(3);
    }

    boolean reserve(UUID pilot,UUID command,Fixture fixture) {
        return reserve(pilot,command,fixture,PROPOSED_MICRO_EUR);
    }

    boolean reserve(UUID pilot,UUID command,Fixture fixture,int authorized) {
        if(authorized<HOLD || authorized>PROPOSED_MICRO_EUR) return false;
        return Boolean.TRUE.equals(tx.execute(status -> {
            // Separate statements: read the committed ledger after acquiring the pilot lock.
            var rows=db.queryForList("""
                SELECT ceiling FROM coach_pilot.budget
                WHERE pilot=? AND NOT stopped AND expires_at>clock_timestamp() FOR UPDATE
                """,Integer.class,pilot);
            if(rows.isEmpty()) return false;
            return db.update("""
                INSERT INTO coach_pilot.reservation(pilot,command,fixture,state,amount)
                SELECT ?,?,?,'HELD',? FROM coach_pilot.reservation WHERE pilot=?
                HAVING coalesce(sum(amount),0)+?<=?
                   AND count(*) < 10
                   AND count(*) FILTER(WHERE state<>'DONE')=0
                ON CONFLICT DO NOTHING
                """,pilot,command,fixture.name(),HOLD,pilot,HOLD,Math.min(authorized,rows.getFirst()))==1;
        }));
    }

    boolean held(UUID pilot,UUID command,Fixture fixture) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM coach_pilot.budget b JOIN coach_pilot.reservation r USING(pilot)
              WHERE b.pilot=? AND NOT b.stopped AND b.expires_at>clock_timestamp()
                AND r.command=? AND r.fixture=? AND r.state='HELD' AND r.amount=?)
            """,Boolean.class,pilot,command,fixture.name(),HOLD));
    }

    boolean open(UUID pilot) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM coach_pilot.budget
              WHERE pilot=? AND NOT stopped AND expires_at>clock_timestamp())
            """,Boolean.class,pilot));
    }

    void stop(UUID pilot) {
        tx.executeWithoutResult(status -> db.update(
            "UPDATE coach_pilot.budget SET stopped=true WHERE pilot=?",pilot));
    }

    void settle(UUID pilot,UUID command,Receipt receipt) {
        tx.executeWithoutResult(status -> {
            Integer cap=db.queryForObject(
                "SELECT ceiling FROM coach_pilot.budget WHERE pilot=? FOR UPDATE",Integer.class,pilot);
            if(db.update("""
                UPDATE coach_pilot.reservation SET amount=?,state=?
                WHERE pilot=? AND command=? AND state='HELD'
                """,receipt==null?HOLD:receipt.cost(),receipt==null?"UNKNOWN":"DONE",pilot,command)!=1)
                throw new IllegalStateException("Reservation already closed");
            Long spent=db.queryForObject(
                "SELECT sum(amount) FROM coach_pilot.reservation WHERE pilot=?",Long.class,pilot);
            long attempts=db.queryForObject(
                "SELECT count(*) FROM coach_pilot.reservation WHERE pilot=?",Long.class,pilot);
            if(receipt==null || attempts>=10 || spent+HOLD>cap)
                db.update("UPDATE coach_pilot.budget SET stopped=true WHERE pilot=?",pilot);
        });
    }
}
