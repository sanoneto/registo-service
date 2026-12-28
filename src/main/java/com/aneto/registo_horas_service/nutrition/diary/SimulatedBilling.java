package com.aneto.registo_horas_service.nutrition.diary;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class SimulatedBilling {
    static final BigDecimal MAX_COST = new BigDecimal("0.002925");
    static final BigDecimal PRICE = new BigDecimal("5.99");
    static final int MONTHLY=150, DAILY=10, PILOT=200;
    static final String NOTICE="photo-local-v1";
    private final PlusAccounts accounts;
    private final UsageLedger ledger;
    private final DiaryRequests requests;
    private final BigDecimal ceiling;
    private NutritionBillingBridge bridge;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    void connect(NutritionBillingBridge bridge){this.bridge=bridge;}

    SimulatedBilling(PlusAccounts accounts,UsageLedger ledger,DiaryRequests requests,
            @Value("${nutrition.diary.mock-budget-eur:45}") BigDecimal ceiling){
        this.accounts=accounts;
        this.ledger=ledger;
        this.requests=requests;
        this.ceiling=ceiling.min(new BigDecimal("45"));
    }

    record Status(String plan,BigDecimal price,LocalDate until,boolean active,Instant consentAt,
                  String notice,long used,long today,int allowance,int dailyLimit,BigDecimal simulatedEur,BigDecimal chargedEur){}
    enum Action { ACTIVATE, CANCEL, ACCEPT, REVOKE }
    record Change(Action action,String notice){}

    private String subject(UUID owner,LocalDate month){
        return com.aneto.registo_horas_service.security.TrainingSessionLookup.digest("diary/"+month+"/"+owner);
    }

    private boolean active(PlusAccount a,LocalDate day){
        return a!=null && a.active && a.cycle.equals(day.withDayOfMonth(1));
    }

    @Transactional(readOnly=true)
    public Status status(UUID owner){
        LocalDate day=LocalDate.now(DiaryService.LISBON);
        LocalDate month=day.withDayOfMonth(1);
        var a=accounts.findById(owner).orElse(null);
        String key=subject(owner,month);
        long used=ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(key,month);
        boolean enabled=active(a,day);
        var local=new Status("Plus DEV",PRICE,month.plusMonths(1),enabled,enabled?a.consentAt:null,
                NOTICE,used,ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(key,day),
                MONTHLY,DAILY,MAX_COST.multiply(BigDecimal.valueOf(used)),BigDecimal.ZERO);
        return bridge==null ? local : bridge.status(owner,local);
    }

    public Status change(UUID owner,Change command){
        if(command.action()==null) throw new IllegalArgumentException();
        requests.lockQuota();
        LocalDate day=LocalDate.now(DiaryService.LISBON);
        PlusAccount a=accounts.findById(owner).orElseGet(PlusAccount::new);
        if(!active(a,day)){
            a.ownerId=owner;
            a.cycle=day.withDayOfMonth(1);
            a.consentAt=null;
            a.active=false;
        }
        switch(command.action()){
            case ACTIVATE -> a.active=true;
            case CANCEL -> {a.active=false; a.consentAt=null;}
            case REVOKE -> a.consentAt=null;
            case ACCEPT -> {
                if(!a.active || !NOTICE.equals(command.notice())) throw new IllegalArgumentException();
                if(a.consentAt==null) a.consentAt=Instant.now();
            }
        }
        accounts.saveAndFlush(a);
        return status(owner);
    }

    Instant requireConsent(UUID owner,LocalDate day){
        var a=accounts.findById(owner).orElse(null);
        if(!active(a,day)||a.consentAt==null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return a.consentAt;
    }

    void reserve(UUID owner,UUID key,LocalDate day){
        if(bridge!=null && bridge.sandbox()) {
            bridge.reserve(owner,key);
            return;
        }
        LocalDate month=day.withDayOfMonth(1);
        String subject=subject(owner,month);
        ledger.expire(month);
        var reservation=new UsageReservation();
        reservation.id=UUID.nameUUIDFromBytes((subject+"/"+key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if(ledger.existsById(reservation.id)) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var spent=Objects.requireNonNullElse(ledger.reserved(month),BigDecimal.ZERO);
        if(ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(subject,day)>=DAILY
                ||ledger.countBySubjectKeyAndUsageDayGreaterThanEqual(subject,month)>=MONTHLY
                ||ledger.countByUsageDay(day)>=PILOT ||spent.add(MAX_COST).compareTo(ceiling)>0)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        reservation.subjectKey=subject;
        reservation.usageDay=day;
        reservation.reservedEur=MAX_COST;
        ledger.save(reservation);
    }

    void erase(UUID owner){
        accounts.deleteById(owner);
    }
}
