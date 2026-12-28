package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import java.time.OffsetDateTime;

@Component
@ConditionalOnProperty(name="nutrition.diary.enabled",havingValue="true")
class PilotRetention {
    private final JdbcClient db;
    PilotRetention(JdbcClient db){ this.db=db; }

    // Also runs after disabling new invitations. No effect before the pilot migration.
    @Scheduled(fixedDelay=60000)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void expire(){
        if(!db.sql("select to_regclass('registos.nutrition_consent_proof') is not null")
                .query(Boolean.class).single()) return;
        db.sql("select pg_advisory_xact_lock(708150600)").query((r,i)->true).single();
        expireAt(db.sql("select clock_timestamp()").query(OffsetDateTime.class).single());
    }

    void expireAt(OffsetDateTime now){
        var cutoff=now.minusDays(30);
        var month=now.atZoneSameInstant(DiaryService.LISBON).toLocalDate().withDayOfMonth(1)
                .atStartOfDay(DiaryService.LISBON).toOffsetDateTime();
        db.sql("delete from registos.nutrition_month_count where month_start < ?").param(month).update();
        db.sql("delete from registos.nutrition_budget_tail where bucket_end <= ?").param(now.minusHours(768)).update();
        // Keep only a current-month per-user counter, including on day 31.
        db.sql("""
            insert into registos.nutrition_month_count as m(owner_id,month_start,used)
            select owner_id,cast(? as timestamptz),count(*) from registos.nutrition_pilot_usage
            where reserved_at>=? and reserved_at<=? group by owner_id
            on conflict(owner_id) do update set used=m.used+excluded.used
            """).params(month,month,cutoff).update();
        // Round up to the end of the hour. Never release a reservation early.
        db.sql("""
            insert into registos.nutrition_budget_tail as t(bucket_end,held)
            select date_trunc('hour',reserved_at,'UTC')+interval '1 hour',sum(reserved_micro)
            from registos.nutrition_pilot_usage where reserved_at>? and reserved_at<=? group by 1
            on conflict(bucket_end) do update set held=t.held+excluded.held
            """).params(now.minusHours(768),cutoff).update();
        db.sql("""
            insert into registos.nutrition_budget_stop(stopped)
            select true where exists(select 1 from registos.nutrition_pilot_usage where breach and reserved_at<=?)
            on conflict do nothing
            """).param(cutoff).update();
        db.sql("delete from registos.nutrition_pilot_usage where reserved_at<=?").param(cutoff).update();
        db.sql("""
            delete from registos.nutrition_consent_proof
            where (withdrawn_at at time zone 'UTC') + interval '12 months' <= (cast(? as timestamptz) at time zone 'UTC')
            """).param(now).update();
        db.sql("""
            delete from registos.nutrition_invite i where revoked_at<=?
            and not exists(select 1 from registos.nutrition_pilot_usage u where u.owner_id=i.owner_id)
            """).param(cutoff).update();
    }
}
