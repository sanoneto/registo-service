package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.Exercises;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReviewRulesTest {
    @Test void allProfessionalRowsAreDraftsOnly() throws Exception {
        try(var in=getClass().getResourceAsStream("/review-seeds-v1.tsv");
            var factory=Validation.buildDefaultValidatorFactory()){
            var validator=factory.getValidator();
            var seen=new HashSet<String>();
            var phases=new HashSet<com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.OptPhase>();
            int uncertain=0;
            var flags=new StringBuilder();
            for(String line:new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList()){
                var row=line.split("\\t");
                assertTrue(seen.add(row[0]));
                var e=new Exercises();
                e.setName(row[0]);e.setCategory(row[1]);e.setSubcategory(row[2]);
                var auto=ReviewRules.suggest(e,row[3]);
                assertNotNull(auto,row[0]);
                assertEquals(auto,ReviewRules.suggest(e,row[3]));
                var m=auto.metadata();
                assertTrue(validator.validate(m).isEmpty(),row[0]);
                assertFalse(m.primaryMuscles().isEmpty());
                assertTrue(Collections.disjoint(m.primaryMuscles(),m.secondaryMuscles()));
                assertTrue(m.eligibilityExtensions().isEmpty());
                phases.addAll(m.optPhases());
                assertFalse(m.references().isEmpty());
                flags.append(auto.doubts().isEmpty()?"0":"1");
                if(!auto.doubts().isEmpty())uncertain++;
                else assertFalse(m.optPhases().isEmpty());
                if(Set.of("Cossack Squat","Bear Crawl","Kettlebell Swing","Jump Squat").contains(row[0])){
                    e.setCategory(switch(row[0]){case "Cossack Squat" -> "MOBILIDADE"; case "Bear Crawl" -> "CARDIO"; default -> "FINALIZADOR";});
                    assertEquals("LOW",ReviewRules.suggest(e,row[3]).confidence());
                }
                e.setClinicalIndications("Rever");
                assertEquals("LOW",ReviewRules.suggest(e,row[3]).confidence());
                assertNull(ReviewRules.suggest(e,"desconhecido"));
            }
            assertEquals(379,seen.size());
            assertEquals(5,phases.size());
            System.out.println("REVIEW379 detailed="+uncertain);
            if(Boolean.getBoolean("review.report"))System.out.println("FLAGS379="+flags);
        }
    }
    @Test void exactVariantResolvesOnlyItsOwnUncertainty(){
        var e=new Exercises();
        e.setName("Standing Leg Curl");
        e.setCategory("PERNAS");
        e.setSubcategory("Isquiotibiais");
        var result=ReviewRules.suggest(e,"Máquina");
        assertTrue(result.doubts().isEmpty());
        assertEquals("UNILATERAL",result.metadata().laterality().name());
        assertTrue(result.metadata().references().contains("https://www.strengthlog.com/standing-leg-curl/"));
        e.setClinicalIndications("Rever");
        assertFalse(ReviewRules.suggest(e,"Máquina").doubts().isEmpty());
        e.setClinicalIndications(null);
        e.setSubcategory("Outro");
        assertFalse(ReviewRules.suggest(e,"Máquina").doubts().isEmpty());
        e.setName("Dumbbell Leg Curl");
        e.setSubcategory("Isquiotibiais");
        assertFalse(ReviewRules.suggest(e,"Halteres").doubts().isEmpty());
    }

    @Test void noGuessOnUnknownOrArchived(){
        var e=new Exercises();e.setName("Unknown");e.setCategory("PERNAS");
        assertNull(ReviewRules.suggest(e,"Máquina"));
        e.setName("Leg Press");e.setArchived(true);
        assertNull(ReviewRules.suggest(e,"Máquina"));
    }
}
