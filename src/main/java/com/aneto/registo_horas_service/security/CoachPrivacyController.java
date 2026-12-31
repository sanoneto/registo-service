package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import javax.sql.DataSource;
import java.time.Clock;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

// Privacy is independent of the product switch, subscription and preview window.
@RestController
@org.springframework.context.annotation.Lazy(false)
@Profile("dev & !prod & !production")
public class CoachPrivacyController {
    private final TrainingBearerIdentity identity;
    private final TrainingExecutionAuthorization access;
    private final CoachPrivacy privacy;

    public CoachPrivacyController(TrainingBearerIdentity identity, TrainingExecutionAuthorization access,
            DataSource db,@Value("${coach.local.retention-days:35}") int days){
        this.identity=identity;
        this.access=access;
        this.privacy=new CoachPrivacy(db,Clock.systemUTC(),days);
    }

    static String key(String owner) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(("COACH_LOCAL/"+owner).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }

    static Authentication client(TrainingBearerIdentity identity, TrainingExecutionAuthorization access,
                                 String bearer, Authentication principal) {
        var actor=identity.authenticate(bearer);
        if(actor==null) throw new ResponseStatusException(UNAUTHORIZED);
        var owner=access.requireIdentity(actor);
        if (!(principal!=null && principal.isAuthenticated() && owner.equals(principal.getName())
            && actor.getAuthorities().size()==1 && actor.getAuthorities().stream()
                .allMatch(a->Set.of("ROLE_USER","ROLE_ESTAGIARIO").contains(a.getAuthority())))) throw new ResponseStatusException(FORBIDDEN);
        return actor;
    }


    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString="PT1H")
    public void purgeExpired() { privacy.purge(); }

    // Withdrawal remains available after losing the last Training right.
    @DeleteMapping("/api/v1/training/coach/consent")
    public ResponseEntity<Void> withdraw(@RequestHeader("Authorization") String bearer, Authentication principal){
        var actor=client(identity,access,bearer,principal);
        privacy.decide(key(actor.getName()),false,null,null);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

}
