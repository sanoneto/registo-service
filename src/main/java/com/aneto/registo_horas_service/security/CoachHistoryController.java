package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.nutrition.diary.CoachDiaryReader;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingHistoryService;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import static com.aneto.registo_horas_service.security.CoachHistory.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("dev & !prod & !production")
@ConditionalOnProperty(name={"coach.local.enabled","training.progression.preview"},havingValue="true")
public class CoachHistoryController {
    private final TrainingBearerIdentity identity;
    private final TrainingExecutionAuthorization access;
    private final TrainingHistoryService history;
    private final CoachDiaryReader diary;
    private final CoachPrivacy privacy;
    private final Instant until;
    private final Clock clock;

    private final CoachSubscriptions subscriptions;
    private final String product;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper()
        .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public CoachHistoryController(TrainingBearerIdentity identity,TrainingExecutionAuthorization access,
            TrainingHistoryService history,CoachDiaryReader diary,DataSource db, CoachSubscriptions subscriptions,
            @Value("${coach.local.until:1970-01-01T00:00:00Z}") String until,
            @Value("${coach.local.product:}") String product,
            @Value("${coach.local.retention-days:35}") int days){
        this.identity=identity;
        this.access=access;
        this.history=history;
        this.diary=diary;
        this.clock=Clock.systemUTC();
        this.privacy=new CoachPrivacy(db,clock,days);
        this.until=Instant.parse(until);
        this.subscriptions=subscriptions;
        this.product=product;
    }

    private Set<UUID> plans(String owner) {
        if (!clock.instant().isBefore(until) || !product.matches("[A-Za-z0-9_-]{1,80}")) return Set.of();
        return subscriptions.plans(UUID.fromString(owner),product);
    }

    private static String key(String owner) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(("COACH_LOCAL/"+owner).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }

    private Authentication client(String bearer,Authentication principal) {
        var actor=identity.authenticate(bearer);
        if(actor==null) throw new ResponseStatusException(UNAUTHORIZED);
        var owner=access.requireIdentity(actor);
        require(principal!=null && principal.isAuthenticated() && owner.equals(principal.getName())
            && actor.getAuthorities().size()==1 && actor.getAuthorities().stream()
                .allMatch(a->Set.of("ROLE_USER","ROLE_ESTAGIARIO").contains(a.getAuthority())));
        return actor;
    }

    @GetMapping("/api/v1/training/coach/access")
    public ResponseEntity<Set<UUID>> eligible(@RequestHeader("Authorization") String bearer, Authentication principal) {
        String owner=client(bearer,principal).getName();
        var ids=plans(owner);
        if(!ids.isEmpty() && !privacy.status(key(owner)).eligible()) ids=Set.of();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ids);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString="PT1H")
    public void purgeExpired() { privacy.purge(); }

    // Withdrawal remains available after losing the last Training right.
    @DeleteMapping("/api/v1/training/coach/consent")
    public ResponseEntity<Void> withdraw(@RequestHeader("Authorization") String bearer, Authentication principal){
        var actor=client(bearer,principal);
        privacy.decide(key(actor.getName()),false,null,null);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping(value="/api/v1/training/coach/privacy",consumes="application/json")
    public ResponseEntity<CoachPrivacy.Status> privacy(@RequestHeader("Authorization") String bearer,
            Authentication principal,@RequestBody byte[] body){
        String owner=client(bearer,principal).getName();
        String key=key(owner);
        if(body.length>256) throw new ResponseStatusException(BAD_REQUEST);
        try {
            var node=json.readTree(body);
            if(node==null || !node.isObject()) throw new ResponseStatusException(BAD_REQUEST);
            String action=node.path("action").textValue();
            CoachPrivacy.Status state;
            if("REVOKE".equals(action) && node.size()==1)
                state=privacy.decide(key,false,null,null);
            else if("STATUS".equals(action) && node.size()==1) {
                state=privacy.status(key);
                if(plans(owner).isEmpty()) state=new CoachPrivacy.Status(state.notice(),state.revision(),
                    false,state.granted(),false,state.retentionDays());
            } else if("GRANT".equals(action) && node.size()==3 && node.path("notice").isTextual()
                    && node.path("revision").isTextual()){
                require(!plans(owner).isEmpty());
                state=privacy.decide(key,true,node.get("notice").textValue(),node.get("revision").textValue());
            } else throw new ResponseStatusException(BAD_REQUEST);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(state);
        } catch(java.io.IOException e){throw new ResponseStatusException(BAD_REQUEST);}
    }

    public enum Scope { TRAINING, TRAINING_AND_DIARY }
    private static void require(boolean valid){
        if(!valid) throw new ResponseStatusException(FORBIDDEN);
    }

    @GetMapping("/api/v1/training/coach/history/{planId}")
    @Transactional(readOnly=true)
    public ResponseEntity<Report> report(@RequestHeader("Authorization") String bearer, Authentication principal,
            @PathVariable UUID planId,@RequestHeader("X-Coach-History-Scope") Scope scope,
            @RequestParam(defaultValue="NONE") Draft draft){
        try {
            var actor=client(bearer,principal);
            String owner=actor.getName();
            require(plans(owner).contains(planId));
            String key=key(owner);
            var revision=privacy.permit(key);
            require(revision!=null);
            var plan=access.requirePlanRead(planId.toString(),actor);
            require(plan!=null && plan.isContaAssociada() && UUID.fromString(owner).equals(plan.getClienteId())
                && plan.getAprovadoEm()!=null && plan.getAprovadoPor()!=null
                && !plan.getAprovadoPor().equals(plan.getClienteId())
                && (plan.getAcesso()==null || "ACTIVE".equals(plan.getAcesso())));
            var snapshot=access.requireExecutionSnapshot(plan,actor,false);
            var version=history.planVersion(planId,actor);
            var today=LocalDate.now(clock.withZone(LISBON));
            var approved=plan.getAprovadoEm().atZone(LISBON).toLocalDate();
            var start=plan.getDataInicio()==null?approved:LocalDate.parse(plan.getDataInicio());
            if(start.isBefore(approved)) start=approved;
            var end=plan.getDataFim()==null?null:LocalDate.parse(plan.getDataFim());
            require(!start.isAfter(today) && (end==null || !end.isBefore(today)));
            var rows=history.history(planId,actor);
            require(rows.stream().allMatch(row->planId.equals(row.planId())));
            boolean include=scope==Scope.TRAINING_AND_DIARY;
            require(include || draft!=Draft.NUTRITIONIST);
            var days=include?diary.read(actor,planId,today.minusDays(56),today.minusDays(1)):null;
            var source=new Source(today,start,end,version,CoachDiaryReader.scheduled(snapshot),rows,days,rows.size()>=100);
            var result=CoachHistory.report(source,draft);
            require(plans(owner).contains(planId) && (!include || diary.allowed(actor))
                && revision.equals(privacy.permit(key)));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
        } catch(AccessDeniedException | NoSuchElementException e){
            throw new ResponseStatusException(FORBIDDEN);
        } catch(org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException e){
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
    }
}
