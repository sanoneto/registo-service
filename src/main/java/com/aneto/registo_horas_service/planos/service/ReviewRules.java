package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import java.util.*;
import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Muscle.*;
import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Pattern.*;
import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Plane.*;

/** Read-only review suggestions. Never a source of prescription eligibility. */
public final class ReviewRules {
    private ReviewRules() {}
    static final String VERSION="ProAct Review 1.2";
    public record Suggestion(String version, String confidence, List<String> doubts,
                             ExerciseMetadata metadata, String instruction, String safety,
                             String regression, String progression) {}
    private record Movement(Pattern pattern, Plane plane, Muscle main, Muscle secondary,
                            boolean isolated, String cue) {}
    private static Movement move(Pattern pattern, Plane plane, Muscle main, Muscle secondary,String cue){
        return new Movement(pattern,plane,main,secondary,pattern==ISOLATION,cue);
    }
    private static final Map<String,Equipment> GEAR=Map.of(
        "Barra",Equipment.BARBELL,"Halteres",Equipment.DUMBBELL,"Polia",Equipment.CABLE,
        "Máquina",Equipment.MACHINE,"Barra fixa",Equipment.PULL_UP_BAR,"Banco",Equipment.BENCH,
        "Elástico",Equipment.RESISTANCE_BAND,"Kettlebell",Equipment.KETTLEBELL,"Bola suíça",Equipment.STABILITY_BALL);
    private static final Map<String,Muscle> TARGET=new HashMap<>();
    static {
        String[] keys={"Peitoral","Dorsais","Trapézio","Deltoide anterior","Deltoide lateral","Deltoide posterior",
            "Deltoides","Bíceps","Tríceps","Antebraços","Quadricípite","Isquiotibiais","Glúteos","Adutores","Gémeos","Abdominais"};
        Muscle[] values={PECTORALS,LATISSIMUS_DORSI,TRAPEZIUS,DELTOIDS,DELTOIDS,DELTOIDS,DELTOIDS,BICEPS,TRICEPS,FOREARMS,
            QUADRICEPS,HAMSTRINGS,GLUTEALS,ADDUCTORS,CALVES,ABDOMINALS};
        for(int i=0;i<keys.length;i++)TARGET.put(keys[i],values[i]);
    }
    // Each entry describes one documented setup. A different setup must be reviewed.
    private record Variant(String article, Movement motion, Laterality side, Set<Equipment> equipment) {}
    private static Variant setup(String article, Movement motion, Laterality side, Equipment... gear){
        return new Variant("https://www.strengthlog.com/"+article+"/",motion,side,Set.of(gear));
    }
    // Source-specific setups supplement the catalogue. Clinical, category, equipment and target checks still apply.
    private static Variant documented(String name){
        return switch(name){
            case "Decline Barbell Bench Press" -> new Variant("https://www.muscleandstrength.com/exercises/decline-bench-press.html",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Fixe os pés no banco declinado e confirme a altura dos suportes antes de retirar a barra. Controle o percurso até ao peito."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL,Equipment.BENCH,Equipment.RACK));
            case "Larsen Press" -> new Variant("https://barbend.com/larsen-press/",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Com as pernas estendidas sem apoio dos pés, estabilize o tronco no banco. Use proteção na retirada da barra e evite cargas que obriguem a compensar."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL,Equipment.BENCH,Equipment.RACK));
            case "Spoto Press" -> new Variant("https://barbend.com/best-bench-press-accessory-exercises/",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Estabilize a barra sobre o peito, pare ligeiramente acima do tronco sem o tocar e retome o empurrão mantendo a tensão."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL,Equipment.BENCH,Equipment.RACK));
            case "Incline Push-Up" -> new Variant("https://www.strengthlog.com/incline-push-up/",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Apoie as mãos num banco estável e mantenha o corpo alinhado ao aproximar o peito do apoio."),
                Laterality.BILATERAL,Set.of(Equipment.BENCH));
            case "Decline Push-Up" -> new Variant("https://www.strengthlog.com/decline-push-up/",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Apoie os pés no banco e as mãos no chão. Controle a descida sem deixar a bacia cair."),
                Laterality.BILATERAL,Set.of(Equipment.BENCH));
            case "Decline Dumbbell Fly" -> new Variant("https://www.muscleandstrength.com/exercises/decline-dumbbell-flys.html",
                move(ISOLATION,TRANSVERSE,PECTORALS,DELTOIDS,"Fixe os pés no banco declinado. Abra os braços em arco sem ultrapassar a amplitude confortável dos ombros."),
                Laterality.BILATERAL,Set.of(Equipment.DUMBBELL,Equipment.BENCH));
            case "Straight-Arm Pulldown" -> new Variant("https://www.strengthlog.com/straight-arm-lat-pulldown/",
                move(ISOLATION,SAGITTAL,LATISSIMUS_DORSI,DELTOIDS,"Na polia alta com barra, conduza os braços até às coxas mantendo os cotovelos quase estendidos e o tronco estável."),
                Laterality.BILATERAL,Set.of(Equipment.CABLE));
            case "Seal Row" -> new Variant("https://www.strengthlog.com/seal-row/",
                move(HORIZONTAL_PULL,SAGITTAL,LATISSIMUS_DORSI,TRAPEZIUS,"Use um banco elevado próprio para remada. Mantenha o peito apoiado e puxe a barra de baixo do banco sem levantar o tronco."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL,Equipment.BENCH));
            case "Z Press" -> new Variant("https://www.strengthlog.com/z-press/",
                move(VERTICAL_PUSH,FRONTAL,DELTOIDS,TRICEPS,"Sentado no chão, pernas estendidas e costas sem apoio, empurre a barra acima da cabeça sem perder a posição do tronco."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL));
            case "Seated Lateral Raise" -> new Variant("https://www.muscleandstrength.com/exercises/seated-dumbbell-lateral-raise.html",
                move(ISOLATION,FRONTAL,DELTOIDS,null,"Sentado com os pés apoiados, eleve os halteres lateralmente com ligeira flexão dos cotovelos e sem balanço."),
                Laterality.BILATERAL,Set.of(Equipment.DUMBBELL,Equipment.BENCH));
            case "Rope Hammer Curl" -> new Variant("https://www.muscleandstrength.com/exercises/rope-cable-curl.html",
                move(ISOLATION,SAGITTAL,BICEPS,FOREARMS,"Use a corda na polia baixa, palmas frente a frente. Fleta os cotovelos sem deslocar os braços para a frente."),
                Laterality.BILATERAL,Set.of(Equipment.CABLE));
            case "Overhead Cable Triceps Extension" -> new Variant("https://www.strengthlog.com/overhead-cable-triceps-extension/",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Prenda a corda na polia baixa. De costas para a polia, mantenha os braços elevados e estenda os cotovelos sem arquear a lombar."),
                Laterality.BILATERAL,Set.of(Equipment.CABLE));
            case "Cable Triceps Kickback" -> new Variant("https://www.muscleandstrength.com/exercises/cable-tricep-kickback.html",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Use uma pega individual na polia baixa. Incline o tronco com controlo e estenda o cotovelo sem mover o braço."),
                Laterality.UNILATERAL,Set.of(Equipment.CABLE));
            case "Dumbbell Triceps Kickback" -> new Variant("https://www.muscleandstrength.com/exercises/tricep-kickback.html",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Apoie a mão e o joelho no banco. Com o braço junto ao tronco, estenda apenas o cotovelo do lado oposto."),
                Laterality.UNILATERAL,Set.of(Equipment.DUMBBELL,Equipment.BENCH));
            case "Paused Deadlift" -> new Variant("https://www.strengthlog.com/pause-deadlift/",
                move(HINGE,SAGITTAL,GLUTEALS,HAMSTRINGS,"Inicie a elevação com a barra junto ao corpo. Faça uma pausa controlada após a saída do chão antes de completar a extensão."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL));
            case "Dumbbell Bulgarian Split Squat" -> new Variant("https://www.muscleandstrength.com/exercises/one-leg-dumbbell-squat-aka-bulgarian-squat.html",
                move(LUNGE,SAGITTAL,QUADRICEPS,GLUTEALS,"Apoie o pé posterior num banco estável e mantenha os halteres ao lado do corpo. Controle a descida pelo joelho da frente."),
                Laterality.UNILATERAL,Set.of(Equipment.DUMBBELL,Equipment.BENCH));
            case "Dumbbell Split Squat" -> new Variant("https://barbend.com/split-squat/",
                move(LUNGE,SAGITTAL,QUADRICEPS,GLUTEALS,"Com ambos os pés fixos no chão em passada e halteres ao lado do corpo, dobre os joelhos e suba sem mudar os apoios."),
                Laterality.UNILATERAL,Set.of(Equipment.DUMBBELL));
            case "Smith Machine Squat" -> new Variant("https://www.muscleandstrength.com/exercises/smith-machine-squat.html",
                move(SQUAT,SAGITTAL,QUADRICEPS,GLUTEALS,"Regule os batentes da barra guiada. Confirme a trajetória com pouca carga e mantenha os pés apoiados ao descer e subir."),
                Laterality.BILATERAL,Set.of(Equipment.MACHINE));
            case "Barbell Glute Bridge" -> new Variant("https://www.muscleandstrength.com/exercises/barbell-glute-bridge",
                move(ISOLATION,SAGITTAL,GLUTEALS,HAMSTRINGS,"De costas no chão com a barra protegida sobre a bacia, eleve a anca mantendo a parte superior das costas no solo."),
                Laterality.BILATERAL,Set.of(Equipment.BARBELL));
            case "Side-Lying Hip Abduction" -> new Variant("https://www.acefitness.org/resources/everyone/exercise-library/38/side-lying-hip-abduction/",
                move(ISOLATION,FRONTAL,GLUTEALS,null,"Deitado de lado, eleve a perna superior sem rodar a bacia nem inclinar o tronco."),
                Laterality.UNILATERAL,Set.of());
            case "Side-Lying Hip Adduction" -> new Variant("https://www.acefitness.org/resources/everyone/exercise-library/39/side-lying-hip-adduction/",
                move(ISOLATION,FRONTAL,ADDUCTORS,null,"Deitado de lado, apoie o pé da perna superior à frente e eleve a perna inferior mantendo a bacia estável."),
                Laterality.UNILATERAL,Set.of());
            case "Banded Lateral Walk" -> new Variant("https://www.muscleandstrength.com/exercises/lateral-band-walk",
                move(LOCOMOTION,FRONTAL,GLUTEALS,null,"Com o elástico em tensão, dê passos laterais curtos mantendo a bacia nivelada e os joelhos alinhados com os pés."),
                Laterality.ALTERNATING,Set.of(Equipment.RESISTANCE_BAND));
            case "Swiss Ball Plank" -> new Variant("https://www.muscleandstrength.com/exercises/swiss-ball-hover.html",
                move(ANTI_EXTENSION,SAGITTAL,ABDOMINALS,OBLIQUES,"Apoie os antebraços na bola suíça e os pés no solo. Mantenha o corpo alinhado sem deixar a bola deslizar."),
                Laterality.BILATERAL,Set.of(Equipment.STABILITY_BALL));
            case "Lying Leg Raise" -> new Variant("https://www.strengthlog.com/lying-leg-raise/",
                move(ANTI_EXTENSION,SAGITTAL,ABDOMINALS,HIP_FLEXORS,"De costas e com as pernas estendidas, controle a elevação e a descida. Limite a descida antes de perder o controlo lombopélvico."),
                Laterality.BILATERAL,Set.of());
            case "Incline Cable Chest Press" -> new Variant("https://www.acefitness.org/resources/everyone/exercise-library/167/seated-incline-cable-press/",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Sente-se com as costas apoiadas no encosto inclinado. Alinhe as pegas e pressione sem perder o apoio."),
                Laterality.BILATERAL,Set.of(Equipment.CABLE,Equipment.BENCH));
            case "Incline Dumbbell Fly" -> new Variant("https://barbend.com/dumbbell-flye-variations/",
                move(ISOLATION,TRANSVERSE,PECTORALS,DELTOIDS,"Apoie as costas no banco inclinado e mantenha os cotovelos ligeiramente fletidos enquanto abre os braços em arco."),
                Laterality.BILATERAL,Set.of(Equipment.DUMBBELL,Equipment.BENCH));
            case "Overhead Dumbbell Triceps Extension" -> new Variant("https://www.muscleandstrength.com/exercises/two-arm-standing-dumbbell-extension.html",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Em pé, segure um haltere com as duas mãos acima da cabeça. Controle a flexão dos cotovelos sem arquear a lombar."),
                Laterality.BILATERAL,Set.of(Equipment.DUMBBELL));
            case "Incline Barbell Bench Press" -> setup("incline-bench-press",
                move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"No banco inclinado, estabilize as omoplatas e conduza a barra até ao peito sem ressalto."),
                Laterality.BILATERAL,Equipment.BARBELL,Equipment.BENCH,Equipment.RACK);
            case "Incline Dumbbell Press","Decline Dumbbell Press" -> {
                boolean incline=name.startsWith("Incline");
                yield setup(incline?"dumbbell-incline-press":"dumbbell-decline-chest-press",
                    move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,(incline?"Apoie as costas no banco inclinado. ":"Fixe os pés no apoio do banco declinado. ")+"Empurre os halteres acima do peito e controle a descida."),
                    Laterality.BILATERAL,Equipment.DUMBBELL,Equipment.BENCH);
            }
            case "Smith Machine Bench Press","Smith Machine Incline Press" -> {
                boolean incline=name.contains("Incline");
                yield setup(incline?"smith-machine-incline-bench-press":"smith-machine-bench-press",
                    move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Centre o banco "+(incline?"inclinado":"horizontal")+" sob a barra guiada. Ajuste os batentes antes de iniciar o movimento."),
                    Laterality.BILATERAL,Equipment.MACHINE,Equipment.BENCH);
            }
            case "Dumbbell Lateral Raise","Cable Lateral Raise","Machine Lateral Raise" -> {
                boolean cable=name.startsWith("Cable"), machine=name.startsWith("Machine");
                yield setup(cable?"cable-lateral-raise":machine?"machine-lateral-raise":"dumbbell-lateral-raise",
                    move(ISOLATION,FRONTAL,DELTOIDS,null,cable?"Com a polia baixa do lado oposto, afaste o braço lateralmente sem inclinar o tronco.":
                        machine?"Ajuste os apoios da máquina e eleve os braços lateralmente sem encolher os ombros.":
                            "Em pé, eleve os dois halteres lateralmente sem balanço e desça com controlo."),
                    cable?Laterality.UNILATERAL:Laterality.BILATERAL,cable?Equipment.CABLE:machine?Equipment.MACHINE:Equipment.DUMBBELL);
            }
            case "Seated Barbell Shoulder Press" -> setup("seated-barbell-overhead-press",
                move(VERTICAL_PUSH,FRONTAL,DELTOIDS,TRICEPS,"Ajuste o banco com encosto junto ao suporte. Empurre a barra acima da cabeça sem arquear a lombar."),
                Laterality.BILATERAL,Equipment.BARBELL,Equipment.BENCH,Equipment.RACK);
            case "Seated Dumbbell Shoulder Press" -> setup("seated-dumbbell-shoulder-press",
                move(VERTICAL_PUSH,FRONTAL,DELTOIDS,TRICEPS,"Sente-se com as costas apoiadas. Empurre ambos os halteres acima dos ombros e desça sem perder o apoio."),
                Laterality.BILATERAL,Equipment.DUMBBELL,Equipment.BENCH);
            case "Dumbbell Shoulder Press" -> setup("dumbbell-shoulder-press",
                move(VERTICAL_PUSH,FRONTAL,DELTOIDS,TRICEPS,"Na variante em pé, estabilize o tronco e empurre ambos os halteres acima da cabeça."),
                Laterality.BILATERAL,Equipment.DUMBBELL);
            case "Hammer Curl","Incline Dumbbell Curl" -> {
                boolean hammer=name.startsWith("Hammer");
                yield setup(hammer?"hammer-curl":"incline-dumbbell-curl",
                    move(ISOLATION,SAGITTAL,BICEPS,FOREARMS,hammer?"Mantenha as palmas viradas uma para a outra e fleta os cotovelos sem balançar.":
                        "Apoie as costas no banco inclinado. Fleta os cotovelos sem deslocar os braços para a frente."),
                    Laterality.BILATERAL,hammer?new Equipment[]{Equipment.DUMBBELL}:new Equipment[]{Equipment.DUMBBELL,Equipment.BENCH});
            }
            case "Dumbbell Skull Crusher" -> setup("dumbbell-lying-triceps-extension",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Deitado no banco, controle a flexão dos cotovelos com os halteres ao lado da cabeça. Estenda sem embalo."),
                Laterality.BILATERAL,Equipment.DUMBBELL,Equipment.BENCH);
            case "Barbell Overhead Triceps Extension" -> setup("barbell-standing-triceps-extension",
                move(ISOLATION,SAGITTAL,TRICEPS,null,"Na variante em pé, mantenha os braços elevados e controle a barra atrás da cabeça sem arquear o tronco."),
                Laterality.BILATERAL,Equipment.BARBELL);
            case "Chest-Supported Dumbbell Row" -> setup("chest-supported-dumbbell-row",
                move(HORIZONTAL_PULL,SAGITTAL,LATISSIMUS_DORSI,TRAPEZIUS,"Apoie o peito num banco inclinado. Puxe os halteres para os lados do tronco sem levantar o peito."),
                Laterality.BILATERAL,Equipment.DUMBBELL,Equipment.BENCH);
            case "Leg Extension" -> setup("leg-extension",
                move(ISOLATION,SAGITTAL,QUADRICEPS,null,"Alinhe os joelhos com o eixo da máquina e ajuste o rolo acima dos tornozelos. Estenda e regresse sem embalo."),
                Laterality.BILATERAL,Equipment.MACHINE);
            case "Seated Leg Curl","Lying Leg Curl","Standing Leg Curl" -> {
                boolean standing=name.startsWith("Standing"), seated=name.startsWith("Seated");
                yield setup(standing?"standing-leg-curl":seated?"seated-leg-curl":"lying-leg-curl",
                    move(ISOLATION,SAGITTAL,HAMSTRINGS,null,(standing?"Em pé, use as pegas e trabalhe uma perna de cada vez. ":seated?"Sentado, fixe o apoio nas coxas. ":"De barriga para baixo, mantenha a bacia apoiada. ")+"Alinhe o joelho com o eixo e aproxime o calcanhar da nádega."),
                    standing?Laterality.UNILATERAL:Laterality.BILATERAL,Equipment.MACHINE);
            }
            case "Cable Glute Kickback" -> setup("cable-glute-kickback",
                move(ISOLATION,SAGITTAL,GLUTEALS,HAMSTRINGS,"Fixe a tornozeleira na polia baixa. Com apoio estável, leve a perna atrás sem rodar a bacia."),
                Laterality.UNILATERAL,Equipment.CABLE);
            case "Standing Cable Hip Abduction" -> setup("cable-machine-hip-abduction",
                move(ISOLATION,FRONTAL,GLUTEALS,null,"Com tornozeleira na polia baixa, afaste lateralmente a perna de trabalho mantendo o tronco vertical."),
                Laterality.UNILATERAL,Equipment.CABLE);
            case "Glute Bridge" -> setup("glute-bridge",
                move(ISOLATION,SAGITTAL,GLUTEALS,QUADRICEPS,"De costas no chão, dobre os joelhos e apoie os pés. Eleve a bacia até alinhar o tronco e as coxas."),
                Laterality.BILATERAL);
            case "Barbell Hip Thrust" -> setup("hip-thrust",
                move(ISOLATION,SAGITTAL,GLUTEALS,ADDUCTORS,"Apoie a parte superior das costas num banco estável. Eleve a barra sobre a bacia por extensão da anca, sem hiperextensão lombar."),
                Laterality.BILATERAL,Equipment.BARBELL,Equipment.BENCH);
            case "Donkey Kick" -> setup("donkey-kicks",
                move(ISOLATION,SAGITTAL,GLUTEALS,HAMSTRINGS,"Em quatro apoios, mantenha o joelho dobrado e eleve a coxa sem rodar a bacia."),
                Laterality.UNILATERAL);
            default -> null;
        };
    }

    private static Movement movement(String category,String n, List<String> doubts){
        return switch(category){
            case "PEITO" -> n.matches(".*(Fly|Crossover).*")
                ? move(ISOLATION,TRANSVERSE,PECTORALS,DELTOIDS,"Aproxime os braços em arco com ligeira flexão dos cotovelos.")
                : move(HORIZONTAL_PUSH,TRANSVERSE,PECTORALS,TRICEPS,"Estabilize o tronco, empurre e controle a descida sem forçar os ombros.");
            case "COSTAS" -> {
                if(n.contains("Shrug"))yield move(ISOLATION,FRONTAL,TRAPEZIUS,null,"Eleve e baixe as omoplatas sem rodar os ombros.");
                if(n.contains("xtension")&&!n.equals("Reverse Hyperextension")){
                    doubts.add("Confirmar movimento lombar ou extensão da anca.");
                    yield move(HINGE,SAGITTAL,ERECTOR_SPINAE,GLUTEALS,"Controle a posição da bacia e evite hiperextensão lombar.");
                }
                if(n.contains("Pullover")||n.contains("Straight-Arm"))
                    yield move(ISOLATION,SAGITTAL,LATISSIMUS_DORSI,null,"Mova os braços a partir dos ombros, sem arquear o tronco.");
                if(n.equals("Reverse Hyperextension"))yield move(HINGE,SAGITTAL,GLUTEALS,HAMSTRINGS,"Estenda a anca sem forçar a região lombar.");
                if(n.contains("Scapular"))yield move(ISOLATION,FRONTAL,TRAPEZIUS,LATISSIMUS_DORSI,"Controle as omoplatas sem dobrar os cotovelos.");
                if(n.contains("Row"))yield move(HORIZONTAL_PULL,SAGITTAL,LATISSIMUS_DORSI,RHOMBOIDS,"Puxe os cotovelos para trás e controle o regresso sem embalo.");
                yield move(VERTICAL_PULL,FRONTAL,LATISSIMUS_DORSI,BICEPS,"Aproxime os cotovelos do tronco sem balanço e controle o regresso.");
            }
            case "OMBROS" -> {
                if(n.contains("Press")||n.contains("Push-Up"))yield move(VERTICAL_PUSH,FRONTAL,DELTOIDS,TRICEPS,"Empurre mantendo o tronco estável e respeitando a mobilidade do ombro.");
                if(n.contains("Row")||n.contains("Face Pull")||n.contains("Walk")){
                    doubts.add("Confirmar trajetória, articulações e orientação da resistência.");
                    if(n.contains("Walk"))yield move(LOCOMOTION,SAGITTAL,DELTOIDS,ABDOMINALS,"Desloque os apoios gradualmente e mantenha o controlo do tronco.");
                    yield move(n.contains("Upright")?VERTICAL_PULL:HORIZONTAL_PULL,n.contains("Upright")?FRONTAL:TRANSVERSE,DELTOIDS,TRAPEZIUS,"Guie o movimento pelos cotovelos sem forçar a amplitude.");
                }
                yield move(ISOLATION,n.contains("Front")?SAGITTAL:n.contains("Lateral")?FRONTAL:TRANSVERSE,DELTOIDS,TRAPEZIUS,"Eleve os braços na direção indicada sem embalo.");
            }
            case "BRAÇOS" -> {
                if(n.contains("Wrist")||n.contains("Forearm"))yield move(ISOLATION,n.contains("Wrist")?SAGITTAL:TRANSVERSE,FOREARMS,null,"Apoie o antebraço e controle o movimento distal.");
                if(n.contains("Curl"))yield move(ISOLATION,SAGITTAL,BICEPS,FOREARMS,"Fletir os cotovelos sem balançar o tronco. Baixe de forma controlada.");
                if(n.contains("Push-Up")||n.contains("Bench Press"))yield move(HORIZONTAL_PUSH,SAGITTAL,TRICEPS,PECTORALS,"Empurre com os cotovelos próximos do corpo sem perder o alinhamento.");
                yield move(ISOLATION,SAGITTAL,TRICEPS,null,"Estenda os cotovelos de forma controlada sem bloquear a articulação à força.");
            }
            case "PERNAS" -> legs(n,doubts);
            case "CORE" -> core(n,doubts);
            case "CARDIO" -> cardio(n,doubts);
            case "MOBILIDADE","ALONGAMENTO" -> mobility(n,doubts);
            default -> null;
        };
    }

    private static Movement legs(String n,List<String> doubts){
        if(n.matches(".*(Calf|Pogo|Tiptoe).*"))return move(n.contains("Calf")?ISOLATION:LOCOMOTION,SAGITTAL,CALVES,null,"Controle o apoio do antepé e o movimento do tornozelo.");
        if(n.contains("Adduction"))return move(ISOLATION,FRONTAL,ADDUCTORS,null,"Aproxime a perna da linha média sem rodar a bacia.");
        if(n.matches(".*(Abduction|Hydrant|Lateral Walk|Monster Walk|Clamshell|Airplane).*")){
            doubts.add("Confirmar abdução, rotação e estabilidade da bacia.");
            return move(n.contains("Walk")?LOCOMOTION:n.contains("Airplane")?BALANCE:ISOLATION,n.contains("Clamshell")?TRANSVERSE:FRONTAL,GLUTEALS,null,"Estabilize a bacia sem compensar com o tronco.");
        }
        if(n.contains("Reverse Nordic")||n.contains("Extension"))return move(ISOLATION,SAGITTAL,QUADRICEPS,null,"Controle a amplitude do joelho sem movimentos bruscos.");
        if(n.matches(".*(Leg Curl|Hamstring|Glute-Ham).*"))return move(ISOLATION,SAGITTAL,HAMSTRINGS,CALVES,"Controle a flexão dos joelhos mantendo a bacia estável.");
        if(n.matches(".*(Deadlift|Good Morning|Swing|Pull-Through).*"))return move(HINGE,SAGITTAL,n.matches(".*(Romanian|Stiff|Good Morning).*")?HAMSTRINGS:GLUTEALS,n.matches(".*(Romanian|Stiff|Good Morning).*")?GLUTEALS:HAMSTRINGS,"Recue a anca mantendo a coluna estável e estenda a anca sem inclinar o tronco para trás.");
        if(n.matches(".*(Bridge|Thrust|Frog Pump|Kickback|Donkey Kick).*")){
            doubts.add("Confirmar extensão da anca e apoios da variante.");
            return move(ISOLATION,SAGITTAL,GLUTEALS,HAMSTRINGS,"Estenda a anca mantendo a bacia alinhada sem arquear a lombar.");
        }
        if(n.matches(".*(Lunge|Step-|Split Squat).*"))return move(LUNGE,n.contains("Lateral")?FRONTAL:SAGITTAL,QUADRICEPS,GLUTEALS,"Controle a transferência de peso e alinhe o joelho com o pé.");
        if(n.contains("Wall Sit"))doubts.add("Confirmar cadeia de movimento e apoios.");
        if(n.contains("Press"))return move(SQUAT,SAGITTAL,QUADRICEPS,GLUTEALS,"Mantenha a bacia apoiada. Empurre a plataforma com os pés sem bloquear os joelhos.");
        return move(SQUAT,n.contains("Cossack")?FRONTAL:SAGITTAL,QUADRICEPS,GLUTEALS,"Controle a flexão da anca e dos joelhos mantendo o apoio dos pés.");
    }

    private static Movement core(String n,List<String> doubts){
        if(n.equals("Bear Crawl"))return move(LOCOMOTION,SAGITTAL,ABDOMINALS,DELTOIDS,"Avance em quatro apoios com passos curtos sem rodar a bacia.");
        if(n.equals("Bird Dog"))return move(ANTI_ROTATION,TRANSVERSE,ERECTOR_SPINAE,GLUTEALS,"Em quatro apoios, estenda o braço e a perna opostos sem rodar a bacia.");
        if(n.equals("Dead Bug"))return move(ANTI_EXTENSION,SAGITTAL,ABDOMINALS,HIP_FLEXORS,"De costas, desça o braço e a perna opostos mantendo o controlo lombopélvico.");
        if(n.equals("Side Crunch"))return move(LATERAL_FLEXION,FRONTAL,OBLIQUES,ABDOMINALS,"Aproxime lateralmente as costelas da bacia sem puxar pela cabeça.");
        if(n.contains("Carry"))return move(CARRY,SAGITTAL,ABDOMINALS,OBLIQUES,"Caminhe sem inclinar o tronco, mantendo a carga estável.");
        if(n.contains("Pallof"))return move(ANTI_ROTATION,TRANSVERSE,OBLIQUES,ABDOMINALS,"Resista à rotação enquanto afasta as mãos do peito.");
        if(n.contains("Side Plank"))return move(ANTI_LATERAL_FLEXION,FRONTAL,OBLIQUES,GLUTEALS,"Sustente a bacia e evite que o tronco se incline.");
        if(n.matches(".*(Rotation|Twist|Chop|Lift|Wiper|Bicycle).*"))return move(ROTATION,TRANSVERSE,OBLIQUES,ABDOMINALS,"Rode de forma controlada sem forçar a região lombar.");
        if(n.matches(".*(Crunch|Sit-Up|V-Up|Tuck-Up).*"))return move(TRUNK_FLEXION,SAGITTAL,ABDOMINALS,OBLIQUES,"Aproxime as costelas da bacia sem puxar pela cabeça.");
        if(n.matches(".*(Leg Raise|Knee Raise|Kicks|Toes-to-Bar|Knee Tuck|Pike).*")){
            doubts.add("Distinguir flexão da anca e estabilização lombopélvica.");
            return move(ANTI_EXTENSION,SAGITTAL,HIP_FLEXORS,ABDOMINALS,"Controle a bacia enquanto move as pernas.");
        }
        if(n.matches(".*(Superman|Reverse Plank).*")){
            doubts.add("Confirmar trabalho posterior e posição da coluna.");
            return move(BALANCE,SAGITTAL,ERECTOR_SPINAE,GLUTEALS,"Sustente o alinhamento sem hiperextensão da coluna.");
        }
        if(n.matches(".*(Get-Up|Windmill|Halo|Hip Dip|Crawl|Inchworm|Heel Tap|Bird Dog).*")){
            doubts.add("Exercício multiplanar. Rever padrão dominante.");
            return move(BALANCE,SAGITTAL,OBLIQUES,n.contains("Bird Dog")?GLUTEALS:ABDOMINALS,"Mantenha a bacia estável durante as mudanças de apoio.");
        }
        return move(ANTI_EXTENSION,SAGITTAL,ABDOMINALS,OBLIQUES,"Mantenha as costelas alinhadas com a bacia e respire sem perder a estabilidade.");
    }
    private static Movement cardio(String n,List<String> doubts){
        boolean lateral=n.matches(".*(Jack|Skater|Lateral|Star Jump).*");
        boolean rope=n.matches(".*(Rope|Double Under).*");
        if(n.matches(".*(Boxing|Burpee|Ergometer|Jack|Jump|Bound|Crab|Skater|Double Under).*"))
            doubts.add("Confirmar impacto e participação dos membros superiores e inferiores.");
        if(n.contains("Boxing"))return move(ROTATION,TRANSVERSE,DELTOIDS,OBLIQUES,"Controle os golpes e o regresso à guarda.");
        if(n.contains("Ski"))return move(VERTICAL_PULL,SAGITTAL,LATISSIMUS_DORSI,ABDOMINALS,"Coordene a tração e a flexão do tronco sem movimentos bruscos.");
        return move(LOCOMOTION,lateral?FRONTAL:SAGITTAL,rope?CALVES:lateral?GLUTEALS:QUADRICEPS,
            n.contains("Rowing")?LATISSIMUS_DORSI:lateral?CALVES:GLUTEALS,
            rope?"Rode a corda pelos pulsos e aterre suavemente.":"Comece a ritmo confortável e coordene a respiração com o movimento.");
    }
    private static Movement mobility(String n,List<String> doubts){
        doubts.add("Alvo de mobilidade ou alongamento, não necessariamente motor principal. Rever fase OPT e amplitude.");
        Muscle target=n.contains("Quad Stretch")?QUADRICEPS:n.contains("Hamstring")?HAMSTRINGS:
            n.matches(".*(Calf|Ankle|Heel-to-Toe).*")?CALVES:n.contains("Chest")?PECTORALS:
            n.contains("Triceps")?TRICEPS:n.contains("Hip Flexor")?HIP_FLEXORS:
            n.matches(".*(Adductor|Frog|Butterfly|Straddle).*")?ADDUCTORS:
            n.matches(".*(Hip|Pigeon|Figure Four|Shin Box|Squat|Leg Swing).*")?GLUTEALS:
            n.contains("Cobra")?ABDOMINALS:n.contains("Child")?LATISSIMUS_DORSI:
            n.matches(".*(Shoulder|Arm Circle|Swimmer).*")?DELTOIDS:
            n.matches(".*(Wall Slide|Scapular).*")?TRAPEZIUS:n.contains("Cat-Cow")?ERECTOR_SPINAE:OBLIQUES;
        return move(MOBILITY,n.matches(".*(Twist|Rotation|Switch|Open Book|Thread).*")?TRANSVERSE:
            n.matches(".*(Lateral|Side Bend|Straddle|Butterfly|Frog).*")?FRONTAL:SAGITTAL,target,null,
            "Explore a amplitude confortável, sem balanços nem pressão sobre a articulação.");
    }

    private static final Map<String,String> SEEDS=seeds();
    private static Map<String,String> seeds(){
        Map<String,String> rows=new HashMap<>();
        try(var in=ReviewRules.class.getResourceAsStream("/review-seeds-v1.tsv")){
            if(in==null)return Map.of();
            for(String line:new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList()){
                String[] parts=line.split("\\t",2);
                if(parts.length!=2||rows.putIfAbsent(parts[0].toLowerCase(Locale.ROOT),line)!=null)return Map.of();
            }
            return Map.copyOf(rows);
        }catch(java.io.IOException ex){return Map.of();}
    }

    static Suggestion suggest(Exercises e,String material){
        if(e.isArchived()||material==null||e.getName()==null||e.getCategory()==null)return null;
        String n=e.getName().strip(), category=e.getCategory().strip().toUpperCase(Locale.ROOT);
        String expected=SEEDS.get(n.toLowerCase(Locale.ROOT));
        if(expected==null)return null;
        var doubts=new ArrayList<String>();
        String[] parts=expected.split("\\t");
        n=parts[0];
        if(!parts[3].equals(material))return null;
        if(!parts[1].equals(category)){
            doubts.add("Categoria histórica "+category+" diverge da família técnica "+parts[1]+".");
            category=parts[1];
        }
        if(!parts[2].equals(e.getSubcategory()))doubts.add("Subcategoria alterada face ao catálogo de origem.");
        Variant variant=documented(n);
        Movement m=variant==null?movement(category,n,doubts):variant.motion();
        if(m==null)return null;
        boolean mobility=m.pattern==MOBILITY, cardio=category.equals("CARDIO");
        boolean highImpact=n.matches(".*(Jump|Clapping|Pogo|Bound|Running| Run|High Knees|Butt Kicks|Double Under|Burpee|Plank Jack|Seal Jack).*");
        boolean advanced=highImpact||n.contains("Sprint")||n.matches(".*(Handstand|Wall Walk|Pistol|Shrimp|Dragon|Swing|Nordic|Hanging|Single-Leg|Get-Up|Windmill|Overhead Squat|Zercher|Archer|Toes-to-Bar|Pendlay|Inverted|Pull-Up|Chin-Up|Renegade|Airplane|Good Morning|Behind-the|Upright|Commando).*");
        boolean hold=n.matches(".*( Hold|Wall Sit|Isometric Back Extension| Plank|Boat Pose)")||category.equals("ALONGAMENTO");
        boolean one=n.matches(".*(Single-|Lunge|Split Squat|Step-|Side Plank|One-Arm|Concentration|Suitcase|Pistol|Skater Squat|Shrimp|Meadows|Lean.*Raise).*");
        boolean alternating=n.matches(".*(Alternating|Walk|Walking|Climber|Crawl|Cycling|Running| Run|Foot|High Knees|Shoulder Tap|Bird Dog|Dead Bug).*");
        if(variant==null&&n.matches(".*(Shoulder Tap|Side Plank Leg Raise|Plank Up-Down|Plank Hip Dip|Plank Reach|Shoulder Press|Sit-Up|Standing Leg Swing|Elliptical|Stair Climber|Crab Walk|Glute-Ham|Leg Curl|Hip Dip|Extension|Tuck-Up|Lateral Raise|Donkey|Kickback|Hammer Curl|Decline|Split Squat|Paused|Deficit|Incline|Box Squat).*")&&!n.equals("Machine Shoulder Press"))
            doubts.add("Confirmar apoios e execução da variante.");
        if(advanced)doubts.add("Verificar impacto, controlo e pré-requisitos técnicos.");
        if(e.getClinicalIndications()!=null&&!e.getClinicalIndications().isBlank())doubts.add("Indicações clínicas existentes. Avaliação profissional necessária.");
        if(variant==null&&n.matches(".*(Incline|Decline|Landmine|Arnold|Push Press|Cross|Staggered|Smith|Cable Fly|T-Bar|EZ-Bar|High Row|Seal Row|Zottman|Z Press|Skull|JM Press|Tate|Self-Resisted|Star|Curtsy|Ball|Pike|Wall|Banded|Chest-Supported|Side-Lying|Prone|Straight-Arm|Pullover|Isometric|Scapular|Assisted|Larsen|Spoto).*"))
            doubts.add("Confirmar variante, plano de movimento e acessórios.");
        var gear=EnumSet.noneOf(Equipment.class);
        if(GEAR.containsKey(material))gear.add(GEAR.get(material));
        else if(!material.equals("Peso corporal"))doubts.add("Material sem código específico: "+material);
        if(n.contains("Treadmill"))gear=EnumSet.of(Equipment.TREADMILL);
        if(n.contains("Cycling")||n.contains("Bike"))gear=EnumSet.of(Equipment.BIKE);
        if(n.contains("Rowing Ergometer"))gear=EnumSet.of(Equipment.ROWER);
        if(n.matches(".*(Larsen Press|Spoto Press|Dumbbell Squeeze Press|Dumbbell Pullover|Dumbbell Bulgarian Split Squat|Seated Dumbbell Shoulder Press|Barbell Preacher Curl|Dumbbell Preacher Curl).*"))gear.add(Equipment.BENCH);
        if(n.contains("Bench Press")||n.matches(".*(Incline Dumbbell|Decline Dumbbell|Hip Thrust|Dumbbell Fly|Chest-Supported Dumbbell).*"))gear.add(Equipment.BENCH);
        if(n.contains("Step-Up")||n.contains("Step-Down"))gear.add(Equipment.STEP);
        if(n.matches("(High-Bar Back|Low-Bar Back|Front) Squat"))gear.add(Equipment.RACK);
        if(n.contains("Smith")){gear.remove(Equipment.BARBELL);gear.add(Equipment.MACHINE);}
        if(variant!=null){
            if(!variant.equipment().containsAll(gear))
                doubts.add("Acessórios divergentes entre a ficha e a referência técnica.");
            gear.addAll(variant.equipment());
        }
        if(n.contains("Dumbbell")&&!gear.contains(Equipment.DUMBBELL)||n.contains("Barbell")&&!gear.contains(Equipment.BARBELL)
            ||n.contains("Cable")&&!gear.contains(Equipment.CABLE)||n.contains("Band")&&!gear.contains(Equipment.RESISTANCE_BAND))
            doubts.add("O equipamento diverge do nome da variante.");
        var prior=TARGET.get(e.getSubcategory());
        if(prior!=null&&prior!=m.main)doubts.add("O alvo do catálogo difere do padrão inferido.");
        if(ExerciseMetadataService.legacyCategoryConflicts(e.getCategory(),Set.of(m.pattern)))doubts.add("Categoria incompatível com o padrão no motor.");
        var level=advanced||n.matches("Larsen Press|Spoto Press|Z Press|Paused Deadlift")?Level.HIGH:gear.contains(Equipment.MACHINE)
            ||Set.of("Bodyweight Squat","Knee Push-Up","Glute Bridge","Bird Dog","Dead Bug").contains(n)?Level.LOW:Level.MODERATE;
        boolean stability=category.equals("CORE")||hold;
        boolean plyo=n.matches("Clapping Push-Up|Jump Squat|Jumping Lunge|Broad Jump|Pogo Jump|Skater Jump|Lateral Bound and Stick");
        Set<OptPhase> opt=mobility||cardio&&!plyo?Set.of():plyo?Set.of(OptPhase.POWER):
             stability?Set.of(OptPhase.STABILIZATION_ENDURANCE):Set.of(OptPhase.MUSCULAR_DEVELOPMENT);
        if(opt.isEmpty()&&!mobility)doubts.add("Cardio complementar sem fase OPT atribuída.");
        // Phase compatibility is proposed for review, never a phase-level exception.
        boolean strength=Set.of("Barbell Bench Press","High-Bar Back Squat","Low-Bar Back Squat",
            "Front Squat","Conventional Deadlift","Sumo Deadlift","Overhead Barbell Press").contains(n);
        boolean foundation=Set.of("Bodyweight Squat","Knee Push-Up","Glute Bridge","Bird Dog","Dead Bug",
            "Forearm Plank","Seated Cable Row","Machine Chest Press","Lat Pulldown","Leg Press").contains(n);
        if(strength)opt=Set.of(OptPhase.MUSCULAR_DEVELOPMENT,OptPhase.MAXIMAL_STRENGTH);
        if(foundation)opt=stability?Set.of(OptPhase.STABILIZATION_ENDURANCE):
            Set.of(OptPhase.STABILIZATION_ENDURANCE,OptPhase.STRENGTH_ENDURANCE,OptPhase.MUSCULAR_DEVELOPMENT);
        var goal=mobility?Goal.MOBILITY:plyo?Goal.POWER:cardio||stability?Goal.ENDURANCE:Goal.HYPERTROPHY;
        var goals=EnumSet.of(goal);
        if(strength)goals.add(Goal.STRENGTH);
        if(foundation){
            goals.add(Goal.GENERAL_FITNESS);
            goals.add(Goal.ENDURANCE);
        }
        String guide="https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/"+(mobility?"stretching/art-20546848":cardio?"exercise/art-20045517":"strength-training/art-20046031");
        var refs=new LinkedHashSet<>(List.of(VERSION+" · "+category+" · "+m.pattern+" · "+material,
            "https://www.nasm.org/certified-personal-trainer/the-opt-model",guide,
            "https://www.acefitness.org/resources/everyone/exercise-library/"));
        if(variant!=null)refs.add(variant.article());
        if(n.equals("Leg Press"))refs.add("https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/leg-press/vid-20084684");
        if(n.equals("Machine Chest Press"))refs.add("https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/chest-press/vid-20084687");
        if(n.equals("Bird Dog"))refs.add("https://www.acefitness.org/resources/everyone/exercise-library/14/bird-dog/");
        if(!mobility&&!cardio)refs.add("https://www.mayoclinic.org/healthy-lifestyle/fitness/in-depth/weight-training/art-20045842");
        if(!doubts.isEmpty())refs.add(VERSION+" · Revisão detalhada: "+String.join(" ",doubts).substring(0,Math.min(245,String.join(" ",doubts).length())));
        var confidence=doubts.isEmpty()?"MODERATE":"LOW";
        refs.add(VERSION+" · "+confidence+" · "+n);
        var meta=new ExerciseMetadata(Set.of(m.main),m.secondary==null?Set.of():Set.of(m.secondary),
            Set.of(m.pattern),Set.of(m.plane),gear,Set.of(),level,one||advanced||n.equals("Swiss Ball Plank")||variant!=null&&variant.side()==Laterality.UNILATERAL?Level.HIGH:level,level,
            highImpact?Level.HIGH:Level.LOW,variant!=null?variant.side():alternating?Laterality.ALTERNATING:one?Laterality.UNILATERAL:Laterality.BILATERAL,
            hold?Set.of(Contraction.ISOMETRIC):n.equals("Negative Pull-Up")?Set.of(Contraction.ECCENTRIC):
            Set.of(Contraction.CONCENTRIC,Contraction.ECCENTRIC),m.isolated?Articulation.SINGLE_JOINT:Articulation.MULTI_JOINT,
            opt,goals,strength?Set.of(Level.HIGH):Set.of(level),Set.of(advanced||level==Level.HIGH?Capacity.NEEDS_SUPERVISION:Capacity.INDEPENDENT),Set.of(),refs);
        return new Suggestion(VERSION,confidence,List.copyOf(doubts),meta,m.cue,
            highImpact?"Verifique a zona de receção e o controlo do impacto. Interrompa se perder estabilidade.":
            "Respire sem bloquear. Interrompa perante dor ou perda de controlo.",
            hold||cardio?"Reduzir o tempo de esforço.":mobility?"Reduzir a amplitude.":"Reduzir a resistência ou usar apoio adequado.",
            hold||cardio?"Aumentar gradualmente a duração com técnica estável.":mobility?"Explorar gradualmente maior amplitude confortável.":"Aumentar gradualmente o volume mantendo a técnica.");
    }
}
