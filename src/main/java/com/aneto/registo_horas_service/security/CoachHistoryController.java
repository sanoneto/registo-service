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
@ConditionalOnProperty(name={"coach.sim.enabled","training.progression.preview"},havingValue="true")
public class CoachHistoryController {
    private final TrainingBearerIdentity identity;
    private final TrainingExecutionAuthorization access;
    private final TrainingHistoryService history;
    private final CoachDiaryReader diary;
    private final CoachPrivacy privacy;
    private final Instant until;
    private final Clock clock;

    @Autowired
    public CoachHistoryController(TrainingBearerIdentity identity,TrainingExecutionAuthorization access,
            TrainingHistoryService history,CoachDiaryReader diary,DataSource db,
            @Value("${coach.sim.until:1970-01-01T00:00:00Z}") String until,
            @Value("${coach.sim.premium-accounts:}") String accounts,
            @Value("${coach.sim.retention-days:35}") int days){
        this(identity,access,history,diary,new CoachPrivacy(db,Clock.systemUTC(),new CoachPremium(accounts),days),
            Instant.parse(until),Clock.systemUTC());
    }

    CoachHistoryController(TrainingBearerIdentity identity,TrainingExecutionAuthorization access,
            TrainingHistoryService history,CoachDiaryReader diary,CoachPrivacy privacy,Instant until,Clock clock){
        this.identity=identity;
        this.access=access;
        this.history=history;
        this.diary=diary;
        this.privacy=privacy;
        this.until=until;
        this.clock=clock;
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
            var actor=identity.authenticate(bearer);
            if(actor==null) throw new ResponseStatusException(UNAUTHORIZED);
            var owner=access.requireIdentity(actor);
            require(principal!=null && principal.isAuthenticated() && owner.equals(principal.getName())
                && actor.getAuthorities().size()==1 && actor.getAuthorities().stream()
                    .allMatch(a->Set.of("ROLE_USER","ROLE_ESTAGIARIO").contains(a.getAuthority()))
                && clock.instant().isBefore(until));
            String key=CoachSimulation.digest("COACH_SIM/"+owner);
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
            require(clock.instant().isBefore(until) && (!include || diary.allowed(actor))
                && revision.equals(privacy.permit(key)));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
        } catch(AccessDeniedException | NoSuchElementException e){
            throw new ResponseStatusException(FORBIDDEN);
        } catch(org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException e){
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
    }
}
