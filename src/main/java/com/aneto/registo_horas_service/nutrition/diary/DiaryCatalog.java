package com.aneto.registo_horas_service.nutrition.diary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.math.*;
import java.util.*;
import java.util.function.Function;
import static java.util.stream.Collectors.toUnmodifiableMap;

@Component
class DiaryCatalog {
    static final String SOURCE = "USDA FoodData Central · SR Legacy 2018-04 · CC0 · 100 g";
    record Food(int id,String name,BigDecimal kcal,BigDecimal protein,BigDecimal carbs,BigDecimal fats) {}
    record Portion(int foodId, BigDecimal quantity, String unit) {}
    record Item(Food food, String source, BigDecimal quantity, String unit, BigDecimal grams) {}
    record Total(BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fats) {}
    final Map<Integer,Food> foods;
    record Survey(Food food,List<String> aliases) {}
    final Map<Integer,List<String>> survey;

    DiaryCatalog(ObjectMapper mapper) throws IOException {
        try(var stream = new ClassPathResource("nutrition/diary-usda-2018.json").getInputStream()){
            var combined = Arrays.stream(mapper.readValue(stream, Food[].class))
                    .collect(java.util.stream.Collectors.toMap(Food::id, Function.identity()));
            try(var source = new ClassPathResource("nutrition/diary-fndds-2024.json").getInputStream()){
                survey = Arrays.stream(mapper.readValue(source, Survey[].class))
                        .collect(toUnmodifiableMap(row -> row.food().id(), row -> {
                            if(combined.putIfAbsent(row.food().id(),row.food())!=null)
                                throw new IllegalStateException("Duplicate FDC reference");
                            return List.copyOf(row.aliases());
                        }));
            }
            // Local identifier outside the FDC namespace. Values from the pre-baked base label.
            if(combined.putIfAbsent(2000000001,new Food(2000000001,"Base de pizza pré-cozida (Auchan)",
                    new BigDecimal("275"),new BigDecimal("6.50"),new BigDecimal("50.50"),new BigDecimal("4.70")))!=null)
                throw new IllegalStateException("Duplicate pizza base reference");
            foods = Map.copyOf(combined);
        }
    }

    Item snapshot(Portion portion) {
        if(portion == null || !foods.containsKey(portion.foodId())) throw new IllegalArgumentException();
        var quantity = portion.quantity();
        if(quantity == null || quantity.signum() <= 0 || quantity.scale() > 2 || quantity.scale() < 0
                || quantity.compareTo(BigDecimal.valueOf(5000)) > 0) throw new IllegalArgumentException();
        // No validated densities in this edition. Never convert millilitres as grams.
        var grams = switch(Objects.toString(portion.unit(),"")){
            case "g" -> quantity;
            case "kg" -> quantity.movePointRight(3);
            default -> throw new IllegalArgumentException();
        };
        if(grams.compareTo(BigDecimal.valueOf(5000)) > 0) throw new IllegalArgumentException();
        String source=switch(portion.foodId()){
            case 2000000001 -> "Auchan · EAN 5601002114662 · base pré-cozida · 100 g";
            case 2186301 -> "USDA FoodData Central · Branded 2021-12-01 · FDC 2186301 · 100 g";
            case 2664378 -> "USDA FoodData Central · Branded 2023-11-16 · FDC 2664378 · 100 g";
            default -> survey.containsKey(portion.foodId())
                    ? "USDA FoodData Central · FNDDS 2021–23 · 2024-10 · FDC "+portion.foodId()+" · 100 g"
                    : SOURCE;
        };
        return new Item(foods.get(portion.foodId()), source, quantity, portion.unit(), grams);
    }

    static Total total(List<Item> items){
        return new Total(sum(items,Food::kcal),sum(items,Food::protein),sum(items,Food::carbs),sum(items,Food::fats));
    }

    private static BigDecimal sum(List<Item> items, Function<Food,BigDecimal> nutrient){
        BigDecimal value = BigDecimal.ZERO;
        for(var item:items){
            var n = nutrient.apply(item.food());
            if(n == null) return null;
            value = value.add(n.multiply(item.grams()).movePointLeft(2));
        }
        return value.setScale(2,RoundingMode.HALF_UP);
    }
}
