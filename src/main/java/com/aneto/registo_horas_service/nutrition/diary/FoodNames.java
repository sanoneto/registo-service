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
        catalog.survey.forEach((id,names)->names.forEach(name->add(index,id,name)));
        for(String line:ALIASES.lines().toList()){
            var pair=line.split(" ",2);
            int id=Integer.parseInt(pair[0]);
            if(!catalog.foods.containsKey(id)) throw new IllegalStateException("Unknown FDC "+id);
            for(String alias:pair[1].split("\\|")) add(index,id,alias);
        }
        var variants=new HashMap<String,Integer>();
        index.forEach((text,id)->variants.merge("#"+inflection(text),id,(left,right)->left.equals(right)?left:0));
        index.forEach((text,id)->{
            String signature=FoodConcepts.signature(inflection(text));
            if(!signature.isBlank()) variants.merge("@"+signature,id,(a,b)->a.equals(b)?a:0);
        });
        index.putAll(variants);
        return Map.copyOf(index);
    }

    private static void add(Map<String,Integer> index,int id,String name) {
        var previous=index.putIfAbsent(key(name),id);
        if(previous!=null && previous!=id) throw new IllegalStateException("Ambiguous food "+name);
    }

    // Build a second, collision-aware index. Never remove a preparation or meat cut.
    private static String inflection(String phrase) {
        StringJoiner result=new StringJoiner(" ");
        for(String word:phrase.split(" ")) {
            String singular=switch(word) {
                case "paes" -> "pao";
                case "ovos" -> "ovo";
                case "graos" -> "grao";
                case "limoes" -> "limao";
                case "meloes" -> "melao";
                case "pimentoes" -> "pimentao";
                case "feijoes" -> "feijao";
                case "salmoes" -> "salmao";
                case "camaroes" -> "camarao";
                case "nozes" -> "noz";
                case "azeitonas" -> "azeitona";
                case "aneis" -> "anel";
                case "integrais" -> "integral";
                case "naturais" -> "natural";
                case "tomatoes","potatoes","mangoes" -> word.substring(0,word.length()-2);
                case "leaves" -> "leaf";
                case "fishes" -> "fish";
                case "sandwiches","peaches","radishes" -> word.substring(0,word.length()-2);
                case "couscous","asparagus","hummus","cuscuz","brocolos","fries","ananas","as","os","com","das","dos","sem","mais","multicereais","apos","ingles","frances","portugues","japones","chines" -> word;
                default -> {
                    if(word.endsWith("ies") && word.length()>4) yield word.substring(0,word.length()-3)+"y";
                    if(word.length()>3 && word.endsWith("s") && !word.endsWith("ss")) yield word.substring(0,word.length()-1);
                    yield word;
                }
            };
            result.add(singular);
        }
        return result.toString();
    }

    private static Integer lookup(Map<String,Integer> index,String phrase) {
        Integer exact=index.get(phrase);
        if(exact!=null) return exact;
        Integer variant=index.get("#"+inflection(phrase));
        return variant==null || variant==0 ? null : variant;
    }

    static Integer resolve(Map<String,Integer> index,String normalized) {
        Integer full=lookup(index,normalized);
        if(full!=null) return full;
        String portion=normalized.replaceFirst("^(?:porcao|dose|pedacinhos|pedaquinhos|cubinhos) de ","");
        Integer named=lookup(index,portion);
        if(named!=null) return named;
        String core=portion.replaceFirst("^(?:(?:finely |thinly )?(?:chopped|shredded|sliced|diced|julienned)|(?:slices?|strips?|cubes?|pieces?) of|(?:fatias?|rodelas?|tiras?|folhas?|cubos?|pedacos?) de) ","")
                .replaceFirst(" (?:finamente )?(?:em cubinhos|aos bocados|em pedacos pequenos|picad[oa]s?|cortad[oa]s?|fatiad[oa]s?|ralad[oa]s?|ripad[oa]s?|(?:cortad[oa]s? )?(?:em|aos|as) (?:tiras|cubos|rodelas|fatias|juliana|pedacos|palitos))(?: finas?| finos?| finamente)?$","");
        Integer cut=lookup(index,core);
        if(cut!=null) return cut;
        Integer semantic=index.get("@"+FoodConcepts.signature(inflection(core)));
        return semantic==null || semantic==0 ? null : semantic;
    }


    static String grade(DiaryCatalog catalog,Integer id,String label){
        if(id==null || !catalog.foods.containsKey(id)) return "unmatched";
        // Exact refers to the catalogue wording only. Branded substitutes are always estimates.
        return id!=2000000001 && !catalog.survey.containsKey(id) && id!=2186301 && id!=2664378 && key(catalog.foods.get(id).name()).equals(key(label))
                ? "exact" : "approximate";
    }

    private static final String ALIASES="""
            2000000001 base de pizza|base da pizza|massa da pizza|massa de pizza|massa para pizza|massa de pizza assada|massa de pizza cozida|pizza crust|pizza base|baked pizza dough|pizza dough
            170054 molho de tomate|molho de tomate para pizza|tomato sauce|pizza tomato sauce
            172191 raw quail egg
            170845 mussarela|muçarela|mozarela|mozzarela|queijo mussarela|queijo muçarela|mozzarella derretida|queijo mozzarella derretido|melted mozzarella|melted mozzarella cheese
            168322 bacon|bacon picado|bacon em cubinhos|bacon de porco|chopped bacon|diced bacon
            168322 bacon grelhado|bacon de porco grelhado|bacon às tiras grelhado|bacon em tiras grelhado|bacon em fatias grelhado|bacon grelhado crocante|bacon crocante grelhado|bacon grelhado em fatias|grilled bacon|grilled pork bacon|grilled bacon strips|grilled bacon rasher|grilled bacon slice|crispy grilled bacon|pan fried bacon|fried pork bacon|toucinho fumado grelhado
            171477 peito de frango grelhado|peito de frango grelhado sem pele|peito de frango assado|grilled chicken breast|skinless grilled chicken breast|grilled skinless chicken breast|roast skinless chicken breast
            171496 peito de peru grelhado sem pele|grilled skinless turkey breast
            171798 hambúrguer de carne de vaca grelhado|hambúrguer de bovino grelhado|grilled beef patty|grilled beef burger patty
            170237 bife de lombo grelhado|grilled beef sirloin steak
            169249 alface de folha verde|folhas de alface picadas|green lettuce
            169248 alface iceberg ripada|iceberg lettuce shredded
            168558 picles|pepino de conserva|pepino em conserva fatiado|dill cucumber pickle
            170000 cebola roxa em rodelas|cebola roxa picada|cebola branca crua
            170457 tomate fresco|fresh tomato
            169836 batata frita palito|french fry|batata frita em palito
            2186301 crispy fried onion flakes|cebola estaladiça|cebola frita crocante em flocos
            2664378 pão de hambúrguer com sementes de gergelim|pão para hambúrguer com sésamo|pão com gergelim|sesame topped burger bun|sesame seeded bun
            170899 queijo cheddar fundido|melted cheddar cheese|cheddar derretido
            170697 cebola frita panada|cebola frita e panada|cebola panada e frita|breaded fried onion rings|breaded and fried onion rings
            170899 queijo cheddar em fatias|sliced cheddar cheese
            168556 tomato catsup|ketchup de tomate
            174523 barbecue dip|molho de barbecue
            171009 mayonnaise sauce
            167776 pera bartlett
            168462 espinafre cru
            169097 laranja crua
            169967 brócolo cozido
            170438 batata cozida só polpa
            170894 iogurte grego natural magro
            172475 tofu firme natural
            172688 pão de trigo integral
            173424 ovo de galinha cozido
            173904 aveia em flocos
            175168 salmão grelhado|grilled salmon|salmão assado|baked salmon
            167703 queijo cottage magro
            167755 framboesa
            167765 fatia de melancia
            168153 kiwi verde
            168250 lombinho de porco assado
            168409 pepino cru
            168593 semente de girassol torrada com sal
            168917 quinoa
            169092 meloa
            169141 feijão verde cozido
            169910 manga madura
            169949 ameixa
            170162 castanha de caju
            170285 cevada cozida
            170554 chia
            170686 trigo sarraceno cozido
            170886 iogurte natural magro
            171711 mirtilo
            172430 amendoim cru
            172467 tempeh cozinhado
            168556 molho de ketchup
            170697 aro de cebola panado
            172675 pão francês
            172796 pão de cachorro simples
            172816 pão pita branco
            174090 pão de hambúrguer integral
            174916 pita integral
            174925 torrada de pão branco
            170851 queijo ricotta
            172185 omeleta
            173418 queijo de barrar cremoso
            174277 molho shoyu|shoyu
            167668 arroz frito sem carne
            169026 salada coleslaw
            169838 camarão panado e frito
            173625 coxa de frango assada com pele
            173694 robalo grelhado
            174190 bacalhau salgado seco
            174217 mexilhão cozido ao vapor|steamed mussels
            175120 cavala grelhada
            175177 tilápia grelhada
            168013 pão de cereais
            169096 azeitona verde
            173227 chá preto simples
            174289 humus de grão|húmus de grão
            168389 espargo cru
            168421 kale cru
            168426 alho francês cozido
            168449 abóbora cozida
            169229 beringela cozida
            169238 couve frisada cozida
            169252 cogumelo branco cozido
            169977 repolho roxo
            169997 coentro fresco
            170931 pimenta do reino
            171329 pimentão doce
            171982 lula frita
            173946 amora
            2664378 pão com sésamo|pão de sésamo|pão com sementes de sésamo|pão de hambúrguer com sésamo|pão de hambúrguer com sementes de sésamo|pão de hamburger com sésamo|pão de hambúrguer de sésamo|pão de hambúrguer com gergelim|sesame bun|sesame burger bun|sesame hamburger bun|sesame seed bun|sesame seed burger bun|sesame seed hamburger bun
            2186301 cebola crocante|cebola frita crocante|cebola crocante frita|cebola crispy|cebola frita estaladiça|cebola frita em flocos|cebolas fritas crocantes|crispy onions|crispy onion|crispy fried onions|crispy fried onion|fried onion crisps
            169249 alface ripada|alface em tiras finas|alface cortada em tiras|alface frisada verde
            168558 pickles de pepinos|pepinos em pickle|dill pickle|pickle slices
            169836 fries|french fries|batata frita de restaurante
            170237 sirloin steak grilled|grilled sirloin steak
            167776 pear|pera
            168462 spinach|espinafres
            168935 cooked white rice|white rice
            169097 orange|laranja
            169704 cooked long grain brown rice|brown rice
            169967 boiled broccoli|cooked broccoli
            170393 carrot|cenoura
            170438 boiled potato
            170457 tomato|tomatoes|tomates
            170567 almonds|amêndoas
            170872 one percent milk
            170894 fat free greek yogurt|iogurte grego magro
            171413 olive oil
            171477 roasted chicken breast|roast chicken breast
            171688 apple|maçã
            172421 cooked lentils
            172475 firm tofu|tofu firme
            172688 whole wheat bread|pão integral
            173424 boiled egg|hard boiled egg
            173757 cooked chickpeas|grão de bico
            173904 oats|rolled oats|flocos de aveia
            173944 bananas
            175168 grilled atlantic salmon|salmão do atlântico grelhado
            167703 low fat cottage cheese
            167755 raspberry|raspberries|framboesas
            167762 strawberry|strawberries
            167765 watermelon|melancia
            168153 kiwi|kiwifruit
            168250 roast pork tenderloin
            168409 cucumber
            168483 baked sweet potato|batata doce assada
            168593 roasted salted sunflower seeds
            168917 cooked quinoa|quinoa cozida
            168928 cooked pasta|massa cozida
            169092 cantaloupe
            169124 pineapple
            169141 cooked green beans
            169249 lettuce|green leaf lettuce|leaf lettuce
            169291 zucchini|courgette|curgete
            169700 cooked couscous|cuscuz cozido
            169910 mango|manga
            169928 peach|pêssego
            169949 plum|ameixa
            169975 cabbage|repolho
            170000 onion|red onion|raw onion|white onion
            170108 red bell pepper
            170162 cashews|caju
            170187 walnuts|nozes
            170285 cooked pearl barley
            170397 cooked cauliflower|couve flor cozida
            170420 cooked peas|ervilhas cozidas
            170554 chia seeds|sementes de chia
            170686 cooked buckwheat
            170886 plain low fat yogurt
            171269 skim milk|skimmed milk|leite magro
            171705 avocado
            171711 blueberries|mirtilos
            171956 grilled cod|bacalhau fresco grelhado
            172430 raw peanuts
            172467 cooked tempeh
            173709 tuna in water|atum ao natural
            173735 cooked black beans
            174683 grapes|uvas
            175139 sardines in oil|sardinhas em óleo
            175194 cooked kidney beans|feijão encarnado cozido
            168556 tomato ketchup|catsup
            168558 pickles|pickle|picles|picle|pickle de pepino|dill pickles|pickled cucumber|pickled cucumbers|gherkins|cornichons|pepinos em pickles|pepino em pickles
            169248 iceberg lettuce|iceberg
            170295 chicken sandwich with pickles
            170296 fish sandwich with tartar sauce
            170297 fish sandwich with cheese and tartar sauce
            170689 crispy beef taco with cheese and lettuce
            170690 plain cheeseburger
            170691 cheeseburger with condiments
            170692 cheeseburger with vegetables and condiments
            170693 plain hamburger
            170694 hamburger with condiments
            170697 onion rings|fried onion rings
            170710 large hamburger with condiments
            170718 chicken nuggets|nuggets de frango
            170763 soft beef taco with cheese and lettuce
            170764 chicken taco with lettuce and cheese
            171009 mayonnaise|mayo|maionese clássica
            171798 beef patty|beef burger patty|hamburger patty beef
            172038 bean burrito
            172039 bean and cheese burrito
            172234 yellow mustard|mostarda|mustard
            172675 french bread|baguete
            172684 rye bread
            172685 toasted rye bread
            172796 burger bun|plain hamburger bun|pão de hambúrguer branco
            172797 multigrain hamburger bun
            172816 white pita bread
            173277 beef and bean burrito
            173278 beef bean and cheese burrito
            173317 large hamburger with vegetables condiments and mayonnaise
            173319 double cheeseburger with condiments
            173321 chicken tenders|breaded chicken strips
            174090 whole wheat hamburger bun
            174091 whole wheat french bread
            174911 toasted french bread
            174916 whole wheat pita
            174924 white bread|pão de forma branco
            174925 white toast|toasted white bread
            168555 mashed potatoes with milk and butter
            170036 hash browns
            170093 baked potato
            170493 mashed potatoes with milk
            170845 mozzarella cheese
            170848 parmesan|parmesan cheese
            170851 ricotta
            171241 gouda
            171251 swiss cheese
            171579 pesto|pesto sauce|molho pesto
            172106 baked vegetable lasagna
            172175 blue cheese
            172177 brie
            172185 omelette|omelet
            172186 poached egg
            172187 scrambled eggs
            172217 whole milk|leite gordo
            172938 pork salami
            173333 cheese lasagna
            173410 salted butter
            173418 cream cheese
            173419 edam
            173420 feta cheese
            173423 fried egg
            173430 unsalted butter
            174277 soy sauce|molho de soja
            174523 barbecue sauce|bbq sauce|barbecue|bbq
            175200 cooked pinto beans
            175203 cooked white beans
            167668 meatless fried rice
            167680 spaghetti with meat sauce
            168322 fried bacon|crispy bacon
            169026 coleslaw
            169029 spaghetti with meatballs
            169033 spaghetti with tomato sauce
            169838 fried breaded shrimp
            169846 fried breaded fish fillet
            170317 frozen cheese pizza baked
            170899 cheddar cheese
            171075 roasted chicken breast with skin
            171496 roasted turkey breast without skin
            172114 meat lasagna
            173292 cheese pizza
            173295 pepperoni pizza
            173625 roasted chicken thigh with skin
            173630 roasted chicken wing with skin
            173694 grilled sea bass
            173707 grilled bluefin tuna
            173718 grilled farmed rainbow trout
            173863 lean ham
            173864 regular sliced ham
            174190 salted dried cod
            174217 cooked mussels
            174249 cooked octopus
            175120 grilled atlantic mackerel
            175155 grilled wild rainbow trout
            175177 grilled tilapia
            175180 cooked shrimp|cooked prawns
            168013 multigrain bread
            168875 cooked medium grain brown rice
            169096 green olives|azeitonas verdes
            169098 orange juice
            169640 honey
            169655 sugar|açúcar
            170184 raw pistachios
            170273 dark chocolate seventy to eighty five percent
            170291 nachos with cheese
            170292 loaded nachos with cheese beans beef and tomato
            170581 hazelnuts|avelãs
            172687 wheat toast
            173227 black tea|chá preto
            173269 bacon egg and cheese croissant
            173270 ham egg and cheese croissant
            173271 sausage egg and cheese croissant
            173468 table salt|sal|salt
            173647 tap water
            173933 unsweetened apple juice
            174064 reduced sodium chicken noodle soup
            174125 decaf espresso
            174289 hummus|húmus
            174614 beef frankfurter
            174914 toasted multigrain bread
            174987 butter croissant
            167747 lemon juice
            168155 lime
            168156 lime juice
            168195 clementine
            168389 raw asparagus
            168412 raw endive
            168421 raw kale
            168426 cooked leek
            168448 raw pumpkin
            168449 cooked pumpkin
            169105 tangerine
            169108 purple passion fruit
            169134 pomegranate
            169145 raw beetroot
            169225 peeled cucumber
            169228 raw eggplant
            169229 cooked eggplant
            169230 raw garlic|alho
            169231 raw ginger
            169238 cooked kale
            169246 raw leek
            169251 white mushrooms
            169252 cooked white mushrooms
            169255 raw portobello mushroom
            169276 radish
            169383 yellow bell pepper
            169385 fennel bulb
            169387 arugula|rocket
            169911 honeydew melon
            169914 nectarine
            169926 papaya
            169941 persimmon
            169961 raw green beans
            169977 red cabbage
            169978 cooked red cabbage
            169988 celery
            169989 cooked celery
            169997 cilantro|coriander leaves|coentros
            170005 spring onion|scallions
            170058 cooked turnip
            170068 watercress|agrião
            170388 savoy cabbage
            170389 cooked savoy cabbage
            170427 green bell pepper
            170428 cooked green bell pepper
            170465 raw turnip
            170931 black pepper
            171320 ground cinnamon
            171328 dried oregano
            171329 paprika
            171697 apricot
            171719 sweet cherries
            171722 cranberries
            171891 espresso
            171982 fried squid
            172336 canola oil
            172470 unsalted creamy peanut butter
            173021 fig
            173044 guava
            173946 blackberries
            174223 raw squid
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
