package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.aneto.registo_horas_service.nutrition.diary.DiaryCatalog.*;

class DiaryCatalogTest {
    @Test void catalogAndUnits() throws Exception {
        var c=new DiaryCatalog(new ObjectMapper());
        assertEquals(250,c.foods.size());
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
}
