package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.nutrition.diary.DiaryCatalog.*;

class DiaryCatalogTest {
    @Test void surveyRecipesHaveTraceableValuesAndUnknownSaucesStayOpen() throws Exception {
        var c=new DiaryCatalog(new ObjectMapper());
        var names=FoodNames.index(c);
        assertEquals(2706438,FoodNames.resolve(names,"chicken curry with rice"));
        assertEquals(2710169,FoodNames.resolve(names,"molho de alho"));
        assertNull(FoodNames.resolve(names,"molho incerto branco"));
        assertNull(FoodNames.resolve(names,"muamba"));
        var item=c.snapshot(new Portion(2706438,new BigDecimal("150"),"g"));
        assertTrue(item.source().contains("FNDDS 2021–23 · 2024-10 · FDC 2706438"));
        assertEquals(new Total(new BigDecimal("174.00"),new BigDecimal("7.44"),
                new BigDecimal("22.68"),new BigDecimal("6.00")),total(List.of(item)));
    }

    @Test void catalogAndUnits() throws Exception {
        var c=new DiaryCatalog(new ObjectMapper());
        assertEquals(328,c.foods.size());
        var item=c.snapshot(new Portion(173944,new BigDecimal("0.12"),"kg"));
        assertEquals(new BigDecimal("106.80"), total(List.of(item)).kcal());
        assertTrue(item.source().contains("2018-04"));
        for(String unit:List.of("ml","l","dose","")){
            assertThrows(IllegalArgumentException.class,()->c.snapshot(new Portion(173944,BigDecimal.ONE,unit)));
        }
        for(String value:List.of("-1","0","0.001","5001")){
            assertThrows(IllegalArgumentException.class,()->c.snapshot(new Portion(173944,new BigDecimal(value),"g")));
        }
    }

    @Test void roundsOnlyAfterSummingAndPreservesMissingNutrients(){
        var food=new Food(1,"Teste",BigDecimal.ONE,null,BigDecimal.ZERO,BigDecimal.ONE);
        var item=new Item(food,SOURCE,new BigDecimal("0.40"),"g",new BigDecimal("0.40"));
        var result=total(List.of(item,item));
        assertNull(result.protein());
        assertEquals(new BigDecimal("0.00"),result.carbs());
        assertEquals(new BigDecimal("0.01"),result.kcal());
    }
    @Test void bilingualReferencesPreservePreparationAndUncertainty() throws Exception {
        var c=new DiaryCatalog(new com.fasterxml.jackson.databind.ObjectMapper());
        var index=FoodNames.index(c);
        c.foods.forEach((id,food)->assertEquals(id,FoodNames.resolve(index,FoodNames.key(food.name()))));
        java.util.Map.of("PÃO de hambúrguer com sésamo",2664378,"sesame seed bun",2664378,
                "crispy fried onions",2186301,"Cebola crocante",2186301,"pickles",168558,
                "shredded lettuce",169249,"alface picada",169249,"alface iceberg picada",169248,
                "sliced cucumber",168409,"molho de soja",174277)
            .forEach((label,id)->assertEquals(id,FoodNames.resolve(index,FoodNames.key(label)),label));
        for(String label:List.of("molho incerto","white sauce","condimento incerto","cebola caramelizada",
                "molho de alho incerto","mixed pickles","bread with cheese","fried lettuce"))
            assertNull(FoodNames.resolve(index,FoodNames.key(label)),label);
        for(int id:List.of(2664378,2186301)){
            var item=c.snapshot(new Portion(id,BigDecimal.TEN,"g"));
            assertTrue(item.source().contains("Branded") && item.source().contains(""+id));
        }
    }
    @Test void matchGradeAndSafePluralCuts() throws Exception {
        var c=new DiaryCatalog(new com.fasterxml.jackson.databind.ObjectMapper());
        var index=FoodNames.index(c);
        for(String label:List.of("BÁCON grelhado","fatias de bacon grelhado","grilled bacon strips","bacon grelhado em tiras")){
            Integer id=FoodNames.resolve(index,FoodNames.key(label));
            assertEquals(168322,id);
            assertEquals("approximate",FoodNames.grade(c,id,label));
        }
        java.util.Map.of("pães de hambúrguer com sésamo",2664378,"cebolas fritas crocantes",2186301,
                "alfaces picadas",169249,"tomatoes",170457,"peitos de frango grelhados",171477,
                "grilled chicken breasts",171477,"fatias de maçã",171688,"pickles",168558)
            .forEach((label,id)->assertEquals(id,FoodNames.resolve(index,FoodNames.key(label)),label));
        for(String unknown:List.of("turkey bacon","molho de bacon","molho incerto","chicken wing grilled",
                "bacon cru","bacon vegan grelhado","costeleta grelhada","unknown sauce","pickles de cenoura"))
            assertNull(FoodNames.resolve(index,FoodNames.key(unknown)),unknown);
        assertEquals("exact",FoodNames.grade(c,168556,"KETCHUP"));
        assertEquals("unmatched",FoodNames.grade(c,null,"molho"));
        assertEquals("approximate",FoodNames.grade(c,2186301,c.foods.get(2186301).name()));
    }
}
