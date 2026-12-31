package com.aneto.registo_horas_service.security;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/** Pure counts for one authorised period. Missing observations are never failures. */
final class CoachIndicators {
    private CoachIndicators() {}

    record Rate(int numerator,int denominator) {
        Rate {
            if(numerator<0 || numerator>denominator) throw new IllegalArgumentException("Invalid counts");
        }
        Optional<BigDecimal> percent(){
            if(denominator==0) return Optional.empty();
            return Optional.of(BigDecimal.valueOf(numerator).movePointRight(2)
                .divide(BigDecimal.valueOf(denominator),1,RoundingMode.HALF_UP));
        }
        String display(){
            return percent().map(n->n.toPlainString().replace('.',',')+"%").orElse("sem dados");
        }
    }

    record Meals(int planned,int recorded,int aligned) {
        Meals {
            if(aligned<0 || aligned>recorded || recorded>planned) throw new IllegalArgumentException("Invalid meals");
        }
        Rate coverage(){return new Rate(recorded,planned);}
        Rate adherence(){return new Rate(aligned,recorded);}
        Rate deviations(){return new Rate(recorded-aligned,recorded);}
        int unknown(){return planned-recorded;}
    }

    record Training(List<Rate> weeks) {
        Training {
            weeks=List.copyOf(weeks);
            if(weeks.isEmpty()) throw new IllegalArgumentException("Missing history");
        }
        Rate total(){
            int done=0,planned=0;
            for(var week:weeks){
                done=Math.addExact(done,week.numerator());
                planned=Math.addExact(planned,week.denominator());
            }
            return new Rate(done,planned);
        }
        int changeInSessions(){return weeks.getLast().numerator()-weeks.getFirst().numerator();}
    }
}
