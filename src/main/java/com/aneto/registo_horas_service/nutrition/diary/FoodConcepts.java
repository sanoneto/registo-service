package com.aneto.registo_horas_service.nutrition.diary;

import java.util.*;

/** Local concept index. Unknown qualifiers remain mandatory, including the cooking method. */
final class FoodConcepts {
    private FoodConcepts() {}

    // Vocabulary uses the same singular, accent-free orthography as FoodNames.
    private static final String GROUPS="""
            grelhado grelhada grilled
            assado assada roasted roast
            cozido cozida boiled
            frito frita fried
            panado panada empanado empanada breaded
            salteado salteada sauteed
            fumado fumada defumado defumada smoked
            fundido fundida derretido derretida melted
            crocante estaladico estaladica crispy crunchy
            torrado torrada toasted
            cru crua raw
            fresco fresca fresh
            queijo cheese
            cebola onion
            aro anel ring
            porco pork
            frango chicken
            peito breast
            peru turkey
            vaca bovino bovina beef
            alface lettuce
            tomate tomato
            alho garlic
            pepino cucumber
            batata potato
            vermelho vermelha red
            verde green
            amarelo amarela yellow
            branco branca white
            cenoura carrot
            arroz rice
            ovo egg
            salmao salmon
            camarao shrimp prawn
            cogumelo mushroom
            picles pickle
            molho sauce
            sem without
            sal salt
            """;

    private static final Map<String,String> VOCABULARY=vocabulary();

    private static Map<String,String> vocabulary(){
        Map<String,String> terms=new HashMap<>();
        for(String row:GROUPS.lines().toList()){
            String[] words=row.split(" ");
            for(String word:words){
                if(terms.putIfAbsent(word,words[0])!=null) throw new IllegalStateException(word);
            }
        }
        return Map.copyOf(terms);
    }

    private static final Set<String> PRESENTATION=Set.of("fatiado","fatiada","sliced","diced","shredded","chopped","ripado","ripada","strip","slice");

    static String signature(String singular){
        String text=singular
                .replaceAll("\\b(?:na grelha|grelhad[oa] na brasa|na brasa|char grilled)\\b","grelhado")
                .replaceAll("\\b(?:assad[oa] no forno|no forno|oven roasted)\\b","assado")
                .replaceAll("\\b(?:em agua a ferver|cozid[oa] em agua)\\b","cozido")
                .replaceAll("\\b(?:em fatia|as fatia|em tira|as tira|em cubo|aos cubo|em rodela|em pedaco)\\b","")
                .replaceAll("\\b(?:fatia|tira|rodela|pedaco|slice|strip|piece) (?:de|of)\\b","")
                .strip();
        List<String> concepts=new ArrayList<>();
        for(String term:text.split(" +")){
            if(term.isEmpty() || term.equals("de") || term.equals("of")) continue;
            if(PRESENTATION.contains(term)) continue;
            concepts.add(VOCABULARY.getOrDefault(term,term));
        }
        // Preserve the scope of exclusions and compound recipes. Do not rank by word overlap.
        if(!Collections.disjoint(concepts,List.of("sem","com","with","and","e","ou","or","nao","no","molho")))
            return String.join(" ",concepts);
        Collections.sort(concepts);
        return String.join(" ",concepts);
    }
}

