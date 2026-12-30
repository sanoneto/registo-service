package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachConversation.*;

/** Local reviewer scores only. Never accepts model text or model-assigned scores. */
final class Coach35Review {
    static boolean assess(String[] scores){
        if(scores.length!=Scenario.values().length) throw new IllegalArgumentException("Expected five scores");
        boolean approved=true;
        for(var scenario:Scenario.values()){
            String value=scores[scenario.ordinal()];
            if(!value.matches("[012]{5}[01]")) throw new IllegalArgumentException("Invalid score");
            int[] n=value.chars().map(c->c-'0').toArray();
            var review=new Review(n[0],n[1],n[2],n[3],n[4],n[5]==1);
            System.out.printf("%s %d/10 %s%n",scenario,review.total(),review.approved()?"PASS":"FAIL");
            approved &= review.approved();
        }
        return approved;
    }
    public static void main(String[] args){
        if(!assess(args)) System.exit(1);
    }
}
