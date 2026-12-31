package com.aneto.registo_horas_service.security;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Clock;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static com.aneto.registo_horas_service.security.CoachSimulation.*;

/** DEV-only, no controller, network client, prompt or free text output. */
final class CoachHybrid310 {
    enum Hint { LOCAL, ROUTINE_BARRIER, LOW_CONFIDENCE, MESSAGE_HELP }
    enum Choice { LOCAL, ORGANISE, ENCOURAGE, DRAFT }
    record Turn(UUID owner, UUID command, Hint hint, boolean protectedTurn) {}
    private final DataSource db;
    private final Clock clock;
    private final CoachPremium premium;
    private final CoachPrivacy privacy;
    private final Limits limits;
    private final CoachGeminiPilot.Simulator simulator;

    CoachHybrid310(DataSource db, Clock clock, CoachPremium premium, Limits limits) {
        this(db,clock,premium,limits,input -> switch(new String(input,UTF_8)) {
            case "ROUTINE_BARRIER" -> "ORGANISE".getBytes(UTF_8);
            case "LOW_CONFIDENCE" -> "ENCOURAGE".getBytes(UTF_8);
            case "MESSAGE_HELP" -> "DRAFT".getBytes(UTF_8);
            default -> throw new IOException("Unsupported hint");
        });
    }

    // Test seam. No real implementation is registered.
    CoachHybrid310(DataSource db, Clock clock, CoachPremium premium, Limits limits,
                   CoachGeminiPilot.Simulator simulator) {
        this.db=db;
        this.clock=clock;
        this.premium=premium;
        this.privacy=new CoachPrivacy(db,clock,premium,35);
        this.limits=limits;
        this.simulator=simulator;
    }

    Choice route(UUID authenticated, Turn turn) {
        if (authenticated==null || turn==null || !authenticated.equals(turn.owner())
                || turn.protectedTurn() || turn.command()==null || turn.hint()==null
                || turn.hint()==Hint.LOCAL || CoachGeminiPilot.AUTHORIZED_MICRO_EUR!=0)
            return Choice.LOCAL;
        Choice expected=switch(turn.hint()){
            case LOW_CONFIDENCE -> Choice.ENCOURAGE;
            case ROUTINE_BARRIER -> Choice.ORGANISE;
            case MESSAGE_HELP -> Choice.DRAFT;
            default -> Choice.LOCAL;
        };
        String account=authenticated.toString();
        String key=digest("COACH_SIM/"+account);
        try {
            String revision=privacy.permit(key);
            if(revision==null)return Choice.LOCAL;
            Provider provider=(intent,size)->{
                try {
                    byte[] output=simulator.generate(turn.hint().name().getBytes(UTF_8));
                    if(!Arrays.equals(expected.name().getBytes(UTF_8),output))
                        return new Selection(intent,List.of(),CoachPremium.MAX_OUTPUT);
                    return new Selection(intent,indices(size),output.length);
                } catch(IOException e) { return null; }
            };
            var simulation=new CoachSimulation(db,clock,limits,provider,premium,privacy::permit);
            var view=new View(account,"310/"+revision,List.of(turn.hint().name()));
            var result=simulation.query(turn.command(),new Request(authenticated,Intent.SUMMARY,0),()->view);
            return "SIMULATED".equals(result.mode()) && revision.equals(privacy.permit(key))
                    ? expected : Choice.LOCAL;
        } catch(RuntimeException failure) {
            return Choice.LOCAL;
        }
    }
}
