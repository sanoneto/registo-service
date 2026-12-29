package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import com.aneto.registo_horas_service.planos.service.NutritionService;
import java.time.*;
import java.util.*;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("dev & !prod & !production")
@ConditionalOnProperty(name="coach.sim.enabled", havingValue="true")
public class CoachDevController {
    private final TrainingBearerIdentity identity;
    private final TrainingExecutionAuthorization access;
    private final WorkoutSessionRepository sessions;
    private final CoachSimulation engine;
    private final CoachPrivacy privacy;
    private final TransactionTemplate snapshot;
    private final NutritionService nutrition;
    private final ObjectMapper json = new ObjectMapper()
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Clock clock = Clock.systemUTC();

    @org.springframework.beans.factory.annotation.Autowired
    public CoachDevController(TrainingBearerIdentity identity, TrainingExecutionAuthorization access,
            WorkoutSessionRepository sessions, NutritionService nutrition, DataSource db, PlatformTransactionManager transactions,
            @Value("${coach.sim.until:1970-01-01T00:00:00Z}") String until,
            @Value("${coach.sim.monthly-micros:0}") long budget,
            @Value("${coach.sim.premium-accounts:}") String accounts,
            @Value("${coach.sim.retention-days:35}") int retentionDays) {
        this.identity=identity;
        this.access=access;
        this.sessions=sessions;
        this.nutrition=nutrition;
        // loadForExecution locks the document. Release it before simulating and re-authorise in a fresh transaction.
        snapshot = new TransactionTemplate(transactions);
        snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        CoachPremium premium=new CoachPremium(accounts);
        privacy=new CoachPrivacy(db,clock,premium,retentionDays);
        engine=new CoachSimulation(db,clock,new Limits(Math.min(5000000L,budget),112500,5,
            Instant.parse(until),2000),SIMULATED,premium,privacy::permit);
    }

    CoachDevController(TrainingBearerIdentity identity, TrainingExecutionAuthorization access,
            WorkoutSessionRepository sessions, NutritionService nutrition, DataSource db,
            PlatformTransactionManager transactions, String until, long budget) {
        this(identity,access,sessions,nutrition,db,transactions,until,budget,"",35);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString="PT1H")
    public void purgeExpired() { privacy.purge(); }

    @PostMapping(value="/api/v1/training/coach/privacy", consumes="application/json")
    public ResponseEntity<CoachPrivacy.Status> privacy(@RequestHeader("Authorization") String bearer,
            @RequestBody byte[] body) {
        try {
            var actor=identity.authenticate(bearer);
            if (actor==null) throw new ResponseStatusException(UNAUTHORIZED);
            String key=digest("COACH_SIM/"+access.requireIdentity(actor));
            if (body.length>256) throw new ResponseStatusException(BAD_REQUEST);
            var node=json.readTree(body);
            if (!node.isObject() || !node.path("action").isTextual())
                throw new ResponseStatusException(BAD_REQUEST);
            var action=node.get("action").textValue();
            CoachPrivacy.Status state;
            if ("STATUS".equals(action) && node.size()==1) state=privacy.status(key);
            else if ("REVOKE".equals(action) && node.size()==1)
                state=privacy.decide(key,false,null,null);
            else if ("GRANT".equals(action) && node.size()==3 && node.path("notice").isTextual()
                    && node.path("revision").isTextual() && actor.getAuthorities().stream().allMatch(a ->
                        Set.of("ROLE_USER","ROLE_ESTAGIARIO").contains(a.getAuthority())))
                state=privacy.decide(key,true,node.get("notice").textValue(),node.get("revision").textValue());
            else throw new ResponseStatusException(BAD_REQUEST);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(state);
        } catch (java.io.IOException e) { throw new ResponseStatusException(BAD_REQUEST); }
        catch (Conflict e) { throw new ResponseStatusException(CONFLICT); }
        catch (AccessDeniedException e) { throw new ResponseStatusException(FORBIDDEN); }
        catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException e) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
    }

    @PostMapping(value="/api/v1/training/coach/query", consumes="application/json")
    public ResponseEntity<Result> query(@RequestHeader("Authorization") String bearer,
            @RequestHeader("Idempotency-Key") UUID key, @RequestBody byte[] body) {
        Request request=parse(body);
        try {
            var result=engine.query(key,request,()->snapshot.execute(status -> read(bearer,request)));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
        } catch (Conflict e) { throw new ResponseStatusException(CONFLICT); }
        catch (AccessDeniedException | NoSuchElementException e) { throw new ResponseStatusException(FORBIDDEN); }
    }

    private Request parse(byte[] body) {
        try {
            if (body.length>512) throw new IllegalArgumentException();
            var node=json.readTree(body);
            var index=node.path("dayIndex");
            if (!node.isObject() || node.size()!=3 || !index.isInt() || index.intValue()<0
                || !node.path("planId").isTextual() || !node.path("intent").isTextual())
                throw new IllegalArgumentException();
            var id=UUID.fromString(node.get("planId").textValue());
            if (!id.toString().equalsIgnoreCase(node.get("planId").textValue())) throw new IllegalArgumentException();
            return new Request(id,Intent.valueOf(node.get("intent").textValue()),index.intValue());
        } catch (Exception e) { throw new ResponseStatusException(BAD_REQUEST); }
    }

    private View read(String bearer, Request req) {
        var actor=identity.authenticate(bearer);
        if (actor==null) throw new ResponseStatusException(UNAUTHORIZED);
        String owner=access.requireIdentity(actor);
        if (actor.getAuthorities().stream().anyMatch(a->
            !Set.of("ROLE_USER","ROLE_ESTAGIARIO").contains(a.getAuthority())))
            throw new ResponseStatusException(FORBIDDEN);
        var plan=access.requirePlanRead(req.planId().toString(),actor);
        if (!owner.equals(plan.getNomeAluno()) || plan.getAprovadoEm()==null || plan.getAprovadoPor()==null
            || owner.equals(plan.getAprovadoPor().toString())
            || plan.getAcesso()!=null && !"ACTIVE".equals(plan.getAcesso()))
            throw new ResponseStatusException(FORBIDDEN);
        var content=access.requireExecution(plan,actor);
        var days=content.getPlan();
        if (days==null || req.dayIndex()>=days.size()) throw new ResponseStatusException(BAD_REQUEST);
        var day=days.get(req.dayIndex());
        String version=plan.getLink()+"|"+plan.getAprovadoEm()+"|"+plan.getAprovadoPor();
        var facts=new ArrayList<String>();
        switch(req.intent()) {
            case MEALS -> {
                // Use the same client-visible projection as NutritionPanel, never editor revisions.
                var view=nutrition.view(req.planId(),actor);
                if (view.edit()) throw new ResponseStatusException(FORBIDDEN);
                var published=view.revisions().stream()
                    .filter(r -> "PUBLISHED".equals(r.status()))
                    .max(Comparator.comparingInt(NutritionService.Revision::version));
                if (published.isPresent()) {
                    var revision=published.get();
                    version+="|nutrition:"+revision.version();
                    for (var meal:revision.result().draft().meals()) {
                        String label=java.util.stream.Stream.of(meal.name(),meal.description())
                            .filter(v -> !blank(v)).collect(java.util.stream.Collectors.joining(" · "));
                        if (label.isBlank()) continue;
                        facts.add((blank(meal.time())?"":clip(meal.time(),12)+" — ")+clip(label,120));
                        if (facts.size()==8) break;
                    }
                    break;
                }
                var diet=content.getDietPlan();
                if (diet!=null && diet.getMeals()!=null) for (var m:diet.getMeals()) {
                    if (m==null || blank(m.getDescription())) continue;
                    facts.add((blank(m.getTime())?"":clip(m.getTime(),12)+" — ")+clip(m.getDescription(),120));
                    if (facts.size()==8) break;
                }
            }
            case TODAY, EXERCISES, SUMMARY -> {
                if (req.intent()==Intent.TODAY) {
                    var today=LocalDate.now(clock.withZone(ZoneId.of("Europe/Lisbon"))).getDayOfWeek()
                        .getDisplayName(java.time.format.TextStyle.FULL,Locale.forLanguageTag("pt-PT"));
                    var matches=days.stream().filter(d->d!=null && weekday(today).equals(weekday(d.getDay()))).toList();
                    day=matches.size()==1 ? matches.getFirst() : null;
                }
                if (day!=null && day.getExercises()!=null) for (var e:day.getExercises()) {
                    if (e==null || blank(e.getName())) continue;
                    facts.add(clip(e.getName(),80)+(blank(e.getSets()) || blank(e.getReps()) ? "" :
                        " ("+clip(e.getSets(),16)+" × "+clip(e.getReps(),16)+")"));
                    if (facts.size()==10) break;
                }
            }
            case PENDING -> {
                if (day==null || blank(day.getDay())) throw new ResponseStatusException(BAD_REQUEST);
                var snapshot=sessions.find(owner,req.planId(),day.getDay());
                if (snapshot.isPresent()) {
                    version+="|"+snapshot.get().revision();
                    try {
                        var entries=json.readTree(snapshot.get().history()).at("/active/entries");
                        if (entries.isArray() && !entries.isEmpty()) {
                            int count=0;
                            for (var entry:entries) {
                                if (!entry.isObject()) throw new Conflict();
                                if (!entry.hasNonNull("result")) count++;
                            }
                            facts.add("Séries sem registo na sessão guardada — "+count);
                        }
                    } catch (java.io.IOException e) { throw new Conflict(); }
                }
            }
        }
        return new View(owner,version,facts);
    }
    private static boolean blank(String s) { return s==null || s.isBlank(); }
    private static String clip(String s,int max) { return s.substring(0,Math.min(max,s.length())); }
    private static String weekday(String s) {
        return s==null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceFirst("[- ]feira$","");
    }
}
