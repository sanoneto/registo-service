package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;

@Service
@Profile("!nutrition-sandbox")
@ConditionalOnProperty(name="nutrition.free-pilot.enabled",havingValue="true")
class FreePilot implements NutritionPhotoGate.Budget {
    static final String NOTICE="nutrition-v1.1";
    record Invite(UUID owner,boolean adult,boolean enabled) {}
    record Quota(String state,int remaining,String notice) {}
    private final JdbcClient db;
    private final UUID admin;

    FreePilot(JdbcClient db,@Value("${nutrition.diary.pilot-admin}") UUID admin,
              @Value("${nutrition.commercial.enabled:false}") boolean paid,
              @Value("${nutrition.free-pilot.approved-notice}") String notice){
        if(paid || !NOTICE.equals(notice)) throw new IllegalStateException("Invalid FREE_PILOT configuration");
        this.db=db;
        this.admin=admin;
    }

    private static void require(boolean ok,HttpStatus status){
        if(!ok) throw new ResponseStatusException(status);
    }

    // One transaction lock across replicas. Read budget after locking at READ COMMITTED.
    private void lock(){
        db.sql("select pg_advisory_xact_lock(708150600)").query((r,i)->true).single();
    }

    List<UUID> members(UUID caller){
        require(admin.equals(caller),HttpStatus.FORBIDDEN);
        return db.sql("select owner_id from registos.nutrition_invite where revoked_at is null order by approved_at")
                .query(UUID.class).list();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void manage(UUID caller,Invite command){
        require(admin.equals(caller),HttpStatus.FORBIDDEN);
        UUID id=command.owner();
        require(id!=null && !admin.equals(id),HttpStatus.BAD_REQUEST);
        lock();
        if(!command.enabled()){
            archive(id);
            db.sql("update registos.nutrition_invite set revoked_at=clock_timestamp(),accepted_at=null,notice=null where owner_id=? and revoked_at is null")
                    .param(id).update();
            return;
        }
        require(command.adult(),HttpStatus.BAD_REQUEST);
        var current=members(caller);
        if(current.contains(id)) return;
        require(current.size()<20,HttpStatus.CONFLICT);
        db.sql("""
            insert into registos.nutrition_invite(owner_id) values (?)
            on conflict(owner_id) do update set revoked_at=null,approved_at=now(),accepted_at=null,notice=null
            """).param(id).update();
    }

    private void archive(UUID id){
        db.sql("""
            insert into registos.nutrition_consent_proof(owner_id,accepted_at,notice,withdrawn_at)
            select owner_id,accepted_at,notice,clock_timestamp() from registos.nutrition_invite
            where owner_id=? and revoked_at is null and accepted_at is not null
            """).param(id).update();
    }

    boolean invited(UUID id){
        return db.sql("select exists(select 1 from registos.nutrition_invite where owner_id=? and revoked_at is null)")
                .param(id).query(Boolean.class).single();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void consent(UUID id,String notice,boolean accepted){
        require(NOTICE.equals(notice),HttpStatus.BAD_REQUEST);
        lock();
        if(!accepted) archive(id);
        require(db.sql("update registos.nutrition_invite set notice=?,accepted_at=case when ? then coalesce(accepted_at,clock_timestamp()) else null end where owner_id=? and revoked_at is null")
                .params(accepted?NOTICE:null,accepted,id).update()==1,HttpStatus.FORBIDDEN);
    }

    Quota quota(UUID id){
        boolean accepted=db.sql("select coalesce(notice=? and accepted_at is not null,false) from registos.nutrition_invite where owner_id=? and revoked_at is null")
                .params(NOTICE,id).query(Boolean.class).optional().orElseThrow(()->new ResponseStatusException(HttpStatus.FORBIDDEN));
        int used=db.sql("""
            select count(*) + coalesce((select used from registos.nutrition_month_count
              where owner_id=? and month_start=date_trunc('month',statement_timestamp(),'Europe/Lisbon')),0)
            from registos.nutrition_pilot_usage where owner_id=? and
            reserved_at >= date_trunc('month',statement_timestamp(),'Europe/Lisbon')
            """).params(id,id).query(Integer.class).single();
        return new Quota(accepted?"active":"invited",Math.max(0,150-used),NOTICE);
    }

    @Override public int maxMicro(){return 4500;}

    @Override
    @Transactional(isolation=Isolation.READ_COMMITTED,propagation=Propagation.REQUIRES_NEW)
    public void reservePlus(UUID id,UUID request){
        lock();
        var quota=quota(id);
        require("active".equals(quota.state()),HttpStatus.FORBIDDEN);
        require(quota.remaining()>0,HttpStatus.TOO_MANY_REQUESTS);
        // Rolling 32 days cover month boundaries, time zones and delayed provider reporting.
        boolean safe=db.sql("""
            select coalesce(sum(reserved_micro),0)+5000+
                (select coalesce(sum(held),0) from registos.nutrition_budget_tail
                 where bucket_end>statement_timestamp()-interval '768 hours')<=15000000
                and not exists(select 1 from registos.nutrition_budget_stop)
                and not coalesce(bool_or(breach),false)
            from registos.nutrition_pilot_usage where reserved_at >= clock_timestamp()-interval '768 hours' or breach
            """).query(Boolean.class).single();
        require(safe,HttpStatus.TOO_MANY_REQUESTS);
        require(db.sql("""
            insert into registos.nutrition_pilot_usage(owner_id,request_id,reserved_at,notice)
            values (?,?,clock_timestamp(),?) on conflict do nothing
            """).params(id,request,NOTICE).update()==1,HttpStatus.CONFLICT);
    }

    @Override
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void settlePlus(UUID id,UUID request,int input,int output,long cost,boolean exceeded){
        lock();
        require(db.sql("""
            update registos.nutrition_pilot_usage set measured_micro=?,breach=?
            where owner_id=? and request_id=? and measured_micro is null
            """).params(cost,exceeded || cost>maxMicro(),id,request).update()==1,HttpStatus.CONFLICT);
    }
}
