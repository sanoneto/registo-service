package com.aneto.registo_horas_service.nutrition.diary;

import java.text.Normalizer;
import java.util.*;

final class FoodNames {
    private FoodNames() {}

    static String key(String name) {
        return Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
                .replaceAll("\\p{M}+","").replaceAll("[^a-z0-9]+"," ").strip();
    }

    static Map<String,Integer> index(DiaryCatalog catalog) {
        var index=new HashMap<String,Integer>();
        catalog.foods.forEach((id,food)->add(index,id,food.name()));
        for(String line:ALIASES.lines().toList()){
            var pair=line.split(" ",2);
            int id=Integer.parseInt(pair[0]);
            if(!catalog.foods.containsKey(id)) throw new IllegalStateException("Unknown FDC "+id);
            for(String alias:pair[1].split("\\|")) add(index,id,alias);
        }
        return Map.copyOf(index);
    }

    private static void add(Map<String,Integer> index,int id,String name) {
        var previous=index.putIfAbsent(key(name),id);
        if(previous!=null && previous!=id) throw new IllegalStateException("Ambiguous food "+name);
    }

    private static final String ALIASES="""
            172796 pão de hambúrguer|pão para hambúrguer|pão de hambúrguer simples|pão de cachorro|pão de hamburger|hamburger bun
            171798 hambúrguer de vaca|disco de hambúrguer de vaca|carne de hambúrguer de vaca|hambúrguer de bovino|hambúrguer de carne bovina|hambúrguer de vaca grelhado|hambúrguer de carne de vaca|carne de vaca picada grelhada|hambúrguer de vaca na frigideira
            170693 hambúrguer no pão simples
            170690 cheeseburger
            170899 cheddar|queijo cheddar|fatia de cheddar|queijo cheddar fatiado|cheddar fundido
            168322 bacon frito|bacon crocante|bacon às tiras frito
            169248 alface iceberg|alface americana
            169249 alface|alface verde|folha de alface|alface crua
            170457 tomate|tomate cru|tomate vermelho|rodelas de tomate|tomate em rodelas
            170000 cebola|cebola crua|cebola roxa|cebola roxa crua|cebola branca|rodelas de cebola
            168558 pepino em conserva|pepino em pickle|picles de pepino|pickles de pepino|pepinos em conserva
            168556 molho ketchup
            171009 maionese
            174523 molho bbq|molho de churrasco
            172234 mostarda de mesa
            170697 aros de cebola fritos|anéis de cebola fritos
            169836 batata frita|batatas fritas|batatas fritas em palitos|batatas fritas em palito|batata frita em palitos|batatas fritas aos palitos
            170438 batata cozida|batatas cozidas
            170093 batata assada com pele
            170237 bife do lombo grelhado|bife de lombo de vaca grelhado
            168935 arroz branco|arroz branco cozido|arroz branco de grão longo cozido
            169704 arroz integral cozido
            170108 pimento vermelho|pimento vermelho cru
            170427 pimento verde
            169383 pimento amarelo
            169387 rúcula
            169977 couve roxa
            169251 cogumelos brancos
            170845 mozzarella|queijo mozarela|queijo mozzarella
            170848 parmesão|queijo parmesão
            173420 feta
            173424 ovo cozido|ovos cozidos
            173423 ovo frito|ovos estrelados
            172187 ovo mexido
            171477 peito de frango assado sem pele
            171982 lulas panadas fritas
            169846 filete de peixe panado e frito
            173292 pizza de queijo
            173295 pizza de pepperoni
            169029 esparguete com almôndegas
            169033 esparguete com molho de tomate
            174249 polvo cozido sem molho
            171413 azeite
            173757 grão de bico cozido|grão cozido
            175203 feijão branco cozido
            173735 feijão preto cozido
            172421 lentilhas cozidas
            169967 brócolos cozidos
            169225 pepino sem casca
            168409 pepino
            171705 abacate
            173944 banana
            167762 morango|morangos
            171688 maçã com pele
            169124 ananás|abacaxi
            169098 sumo de laranja
            171891 café expresso|café espresso
            174987 croissant com manteiga na massa
            """;
}
