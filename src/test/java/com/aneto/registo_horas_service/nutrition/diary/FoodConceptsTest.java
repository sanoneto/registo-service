package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FoodConceptsTest {
    private final DiaryCatalog catalog;
    private final Map<String,Integer> index;

    FoodConceptsTest() throws Exception {
        catalog=new DiaryCatalog(new ObjectMapper());
        index=FoodNames.index(catalog);
    }

    private Integer match(String text){
        return FoodNames.resolve(index,FoodNames.key(text));
    }

    @Test void allReferencesHaveUnambiguousCanonicalNamesAndPresentationVariants(){
        assertEquals(334,catalog.foods.size());
        catalog.foods.forEach((id,food)->{
            String upper=food.name().toUpperCase(Locale.ROOT).replace(" "," - ");
            assertEquals(id,match(upper),upper);
            assertEquals(id,match("fatias de "+upper),upper);
            assertEquals(id,match("sliced "+upper),upper);
        });
    }

    @Test void sideDishesKeepUnknownPreparationsForReview(){
        Map.of("batata frita palito",169836,"carne de porco cozida",2705862,"chouriço fatiado",2706179,
               "cenoura cozida",2710793,"couve galega cortada",2709579,"tomate pelado",2709722,"salsa fresca",2709796)
            .forEach((label,id)->{
                assertEquals(id,match(label),label);
                assertEquals("approximate",FoodNames.grade(catalog,id,label));
            });
        for(String label:List.of("salamo","molho incerto","calulu","carne de porco estufada","espinafres estufados","puré de abóbora"))
            assertNull(match(label),label);
    }

    @Test void pizzaAndCataloguePresentation() {
        catalog.foods.forEach((id,food)->assertEquals(id,match("porção de "+food.name()),food.name()));
        Map.of(2000000001,List.of("massa de pizza","pizza crust"),170054,List.of("molho de tomate"),
               170845,List.of("mussarela","queijo muçarela","mozzarella"),2710792,List.of("brócolos","brocolis"),
               2707178,List.of("ovos de codorniz","boiled quail eggs"),2706206,List.of("fiambre","cubinhos de fiambre"),
               168322,List.of("bacon picado","diced bacon")).forEach((id,names)->names.forEach(name->{
            assertEquals(id,match(name),name);
            assertEquals("approximate",FoodNames.grade(catalog,id,name),name);
        }));
        for(String name:List.of("bacon vegetal","massa de pizza crua","fiambre de peru","molho incerto","pizza de brócolos"))
            assertNull(match(name),name);
        assertEquals(172191,match("ovo de codorniz cru"));
        assertTrue(catalog.snapshot(new DiaryCatalog.Portion(2000000001,java.math.BigDecimal.TEN,"g")).source().contains("5601002114662"));
    }

    @Test void semanticVariantsKeepUncertainty(){
        Map<Integer,List<String>> variants=Map.of(
            170899,List.of("queijo cheddar fundido","cheddar derretido","fatia de queijo cheddar derretida","melted cheddar cheese","cheddar cheese melted"),
            168322,List.of("bacon na grelha","bacon de porco na brasa","tiras de bacon grelhadas","bacon strips grilled","grilled slices of pork bacon"),
            170697,List.of("cebola panada frita em rodelas","rodelas de cebola fritas e panadas","breaded fried onion rings","fried breaded onion"),
            171477,List.of("peitos de frango na grelha","chicken breasts grilled","peito de frango no forno"),
            169249,List.of("shredded green leaf lettuce","lettuce shredded"),
            170457,List.of("tomates em fatias","fresh sliced tomatoes"));
        variants.forEach((id,labels)->labels.forEach(label->{
            assertEquals(id,match(label),label);
            assertEquals("approximate",FoodNames.grade(catalog,id,label),label);
        }));
        assertEquals("exact",FoodNames.grade(catalog,168556,"Ketchup"));
    }

    @Test void unresolvedRecipesAndAmbiguousCutsAreNeverGuessed(){
        for(String text:List.of("cebola frita em rodelas","fried onion slices","cebola frita sem panado",
                "cebola frita caramelizada","molho de cheddar fundido","cheddar sauce","cheddar vegan",
                "bacon grelhado de peru","bacon vegetal","grilled chicken wings","frango cru grelhado",
                "molho incerto","condimento especial","bacon com molho","onion rings without breading",
                "pimenta vermelha","chicken breast without salt and sauce")){
            assertNull(match(text),text);
            assertEquals("unmatched",FoodNames.grade(catalog,match(text),text));
        }
    }
}

