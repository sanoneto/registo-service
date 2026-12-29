package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.security.TrainingBearerIdentity.VerifiedUsername;
import com.aneto.registo_horas_service.security.TrialExpiryGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/training/diary")
@ConditionalOnProperty(name="nutrition.diary.enabled",havingValue="true")
class DiaryController implements TrialExpiryGuard.PilotDiary {
    @Override public boolean freePilotEnabled() { return free != null; }

    private final DiaryService service;
    private final DiaryCatalog catalog;
    private final Set<String> adults;

    DiaryController(DiaryService service, DiaryCatalog catalog,
                    @Value("${nutrition.diary.verified-adults:}") String adults){
        this.service=service;
        this.catalog=catalog;
        this.adults=new HashSet<>(Arrays.asList(adults.split(",")));
    }

    private UUID pilotAdmin;
    private boolean expanded;

    @org.springframework.beans.factory.annotation.Autowired
    void configurePilot(@Value("${nutrition.diary.pilot-admin:}") String admin,
                        @Value("${nutrition.diary.pilot-expanded:false}") boolean approved) {
        if(admin.isBlank() && !approved) { adults.clear(); return; }
        UUID id=UUID.fromString(admin);
        if(!adults.contains(id.toString()) || adults.size()>(commercial==null?20:21))
            throw new IllegalArgumentException("Invalid Nutrition pilot scope");
        for(String member:adults)
            if(!UUID.fromString(member).toString().equals(member))
                throw new IllegalArgumentException("Invalid Nutrition member");
        pilotAdmin=id;
        expanded=approved;
    }

    @GetMapping("/access")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void access(Authentication actor){ owner(actor); }

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private FreePilot free;

    private FreePilot pilot(){
        if(free==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return free;
    }

    @GetMapping("/pilot/invitations")
    List<UUID> members(Authentication actor){return pilot().members(owner(actor));}

    @PutMapping("/pilot/invitations")
    void invite(Authentication actor,@RequestBody FreePilot.Invite invitation){
        pilot().manage(owner(actor),invitation);
    }

    @GetMapping("/pilot/quota")
    FreePilot.Quota quota(Authentication actor){
        UUID id=owner(actor);
        FreePilot pilot=pilot();
        // Only the configured manager uses the administrative simulation.
        return id.equals(pilotAdmin) ? new FreePilot.Quota("manager",0,FreePilot.NOTICE) : pilot.quota(id);
    }

    record Consent(String notice,boolean accepted) {}

    @PutMapping("/pilot/consent")
    void consent(Authentication actor,@RequestBody Consent command){
        pilot().consent(owner(actor),command.notice(),command.accepted());
    }

    private UUID owner(Authentication actor){
        if(actor==null || !(actor.getDetails() instanceof VerifiedUsername)
                || actor.getAuthorities().size()!=1)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        UUID id;
        try {id=UUID.fromString(actor.getName());}
        catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
        if(free!=null && pilotAdmin==null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(free!=null && !id.equals(pilotAdmin)){
            // The verified account owns the invitation, independent of its professional role.
            if(!actor.isAuthenticated() || !free.invited(id))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            return id;
        }
        if(!adults.contains(actor.getName())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        String role=actor.getAuthorities().iterator().next().getAuthority();
        if(id.equals(pilotAdmin) ? !"ROLE_ADMIN".equals(role) :
                !"ROLE_USER".equals(role) || (pilotAdmin!=null && !expanded))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return id;
    }

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private NutritionPhotoGate commercial;

    record Candidate(Integer foodId,int grams,String confidence,boolean confirmed,String name,String match) {}

    // The first suggestion also remains readable by cached single-item clients.
    record PhotoResult(Integer foodId,int grams,String confidence,boolean confirmed,java.util.List<Candidate> items) {}
    @PostMapping(value="/plus/analyses", consumes="image/jpeg")
    ResponseEntity<PhotoResult> commercialPhoto(Authentication actor,@RequestHeader("Idempotency-Key") UUID key,
            @RequestHeader("X-Nutrition-Consent") String consent,java.io.InputStream body) {
        UUID id=owner(actor);
        if(commercial==null || (free==null && !expanded) || pilotAdmin==null || id.equals(pilotAdmin))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        try {
            var items=commercial.analyze(id,key,consent,body).stream()
                    .map(s -> new Candidate(s.foodId(),s.grams(),"incerta",false,s.name(),FoodNames.grade(catalog,s.foodId(),s.name()))).toList();
            var first=items.get(0);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(new PhotoResult(first.foodId(),first.grams(),first.confidence(),false,items));
        } catch(java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private DiaryPlans plans;

    @GetMapping("/plans")
    ResponseEntity<List<DiaryPlans.Context>> plans(Authentication actor, @RequestParam(required=false) UUID selected) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(plans.available(owner(actor),actor,selected));
    }

    @GetMapping("/foods")
    Collection<DiaryCatalog.Food> foods(Authentication actor){
        owner(actor);
        return catalog.foods.values();
    }

    @GetMapping
    DiaryService.Period period(Authentication actor,@RequestParam LocalDate from,@RequestParam int days,
                               @RequestAttribute(value=TrialExpiryGuard.WORKOUTS,required=false) Boolean workouts){
        UUID id=owner(actor);
        return service.period(id,from,days,free==null || id.equals(pilotAdmin) || Boolean.TRUE.equals(workouts));
    }

    @PostMapping("/meals")
    DiaryService.Meal create(Authentication actor,@RequestBody DiaryService.Command command){
        return service.save(owner(actor),null,command);
    }

    @PutMapping("/meals/{id}")
    DiaryService.Meal edit(Authentication actor,@PathVariable UUID id,@RequestBody DiaryService.Command command){
        return service.save(owner(actor),id,command);
    }

    @DeleteMapping("/meals/{id}")
    void remove(Authentication actor,@PathVariable UUID id,@RequestParam long revision){
        service.remove(owner(actor),id,revision);
    }

    @PostMapping("/water")
    DiaryService.Water drink(Authentication actor,@RequestBody DiaryService.Water water){
        return service.drink(owner(actor),water);
    }

    @DeleteMapping("/water/{id}")
    void removeWater(Authentication actor,@PathVariable UUID id,@RequestParam long revision){
        service.removeWater(owner(actor),id,revision);
    }

    @GetMapping("/export")
    DiaryService.Archive export(Authentication actor){return service.export(owner(actor));}

    @DeleteMapping
    void erase(Authentication actor,@RequestHeader("X-Confirm-Erase") String confirmation){
        if(!"APAGAR".equals(confirmation)) throw new IllegalArgumentException();
        service.erase(owner(actor));
    }

    private UUID simulationOwner(Authentication actor){
        UUID id=owner(actor);
        if(free!=null && !id.equals(pilotAdmin)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return id;
    }

    @GetMapping("/plus")
    SimulatedBilling.Status plus(Authentication actor){return service.plus(simulationOwner(actor));}

    @PutMapping("/plus")
    SimulatedBilling.Status change(Authentication actor,@RequestBody SimulatedBilling.Change command){
        return service.change(simulationOwner(actor),command);
    }

    @PostMapping("/analyses")
    DiaryService.Suggestion mock(Authentication actor,@RequestHeader("Idempotency-Key") UUID key,
                                 jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        if(request.getInputStream().read()!=-1) throw new IllegalArgumentException();
        return service.mock(simulationOwner(actor),key);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Void> status(ResponseStatusException error){return ResponseEntity.status(error.getStatusCode()).build();}

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalid(){}

    @ExceptionHandler({DataIntegrityViolationException.class,OptimisticLockingFailureException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    void conflict(){}
}
