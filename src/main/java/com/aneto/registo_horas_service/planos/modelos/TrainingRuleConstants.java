package com.aneto.registo_horas_service.planos.modelos;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TrainingRuleConstants {

    private TrainingRuleConstants() {}

    public static final String CATEGORIA_CARDIO = "CARDIO";
    public static final int CARDIO_OBRIGATORIO_POR_DIA_CORE = 2;
    public static final int CARDIO_OBRIGATORIO_POR_DIA_MANUTENCAO = 1;

    public static final Map<String, Double> MET_POR_CATEGORIA = Map.ofEntries(
            Map.entry("PEITO", 5.0),
            Map.entry("COSTAS", 5.0),
            Map.entry("PERNAS", 6.0),
            Map.entry("OMBROS", 4.5),
            Map.entry("BRAÇOS", 4.0),
            Map.entry("CORE", 4.0),
            Map.entry("REAB/MOBILIDADE", 2.5),
            Map.entry("MOBILIDADE", 2.5),
            Map.entry("REABILITAÇÃO", 2.5),
            Map.entry("ALONGAMENTO", 2.0),
            Map.entry("FINALIZADOR", 8.0),
            Map.entry("CARDIO", 7.0)
    );
    public static final double MET_DEFAULT = 4.5;

    public static final Map<String, String> EXERCISE_MAP;
    static {
        Map<String, String> map = new java.util.HashMap<>();

        // --- Treino Convencional (alinhado com registos.exercises) ---
        map.put("agachamento cálice", "Agachamento Cálice");
        map.put("agachamento goblet", "Agachamento Goblet");
        map.put("puxada corda", "Pulldown Corda");
        map.put("pulldown corda", "Pulldown Corda");
        map.put("ywt", "Y-W-T");
        map.put("y-w-t", "Y-W-T");
        map.put("mobilidade tornozelo", "Knee-to-Wall");
        map.put("tornozelo", "Knee-to-Wall");
        map.put("equilíbrio unipodal", "Equilíbrio Unipodal");
        map.put("prancha", "Prancha Abdominal");
        map.put("prancha abdominal", "Prancha Abdominal");
        map.put("cat cow", "Cat Cow");
        map.put("cat-cow", "Cat Cow");
        map.put("bird dog", "Bird Dog");
        map.put("bird-dog", "Bird Dog");
        map.put("dead bug", "Dead Bug");
        map.put("deadbug", "Dead Bug");
        map.put("dips", "Dips");
        map.put("paralelas", "Dips");
        map.put("dips / paralelas", "Dips");
        map.put("stiff", "RDL");
        map.put("rdl", "RDL");
        map.put("stiff / rdl", "RDL");
        map.put("elevações", "Pull-up com Pegada Neutra (Neutral Grip)");
        map.put("pull-ups", "Pull-up com Pegada Neutra (Neutral Grip)");
        map.put("elevações / pull-ups", "Pull-up com Pegada Neutra (Neutral Grip)");
        map.put("lunge", "Lunge");
        map.put("afundo", "Lunge / Afundo");
        map.put("lunge / afundo", "Lunge / Afundo");
        map.put("flexão de braços", "Flexões");
        map.put("flexao de bracos", "Flexões");

        // --- Mapeamentos e Aliases para Normalização ---
        map.put("push-up com pés elevados", "Flexões com Mãos Elevadas");
        map.put("push up com pés elevados", "Flexões com Mãos Elevadas");
        map.put("puxada à frente na polia", "Puxada à Frente");
        map.put("puxada com barra na polia", "Puxada à Frente");
        map.put("puxada na máquina com pega aberta", "Puxada Pega Aberta");
        map.put("crucifixo invertido com halteres", "Crucifixo Invertido com Halteres no Banco");
        map.put("step up com halteres", "Step Up");
        map.put("cadeira flexora", "Cadeira Flexora Sentada na Máquina");
        map.put("stiff com halteres", "RDL");
        map.put("lunge com halteres", "Lunge");
        map.put("elevação pélvica unipodal", "Elevação Pélvica com Halteres Unilateral");
        map.put("elevação pélvica com halteres em decúbito superior", "Elevação Pélvica com Halteres");
        map.put("abdução de anca em pé", "Abdução de Anca em Pé na Polia");
        map.put("hip thrust com halteres", "Elevação Pélvica com Halteres");
        map.put("hip thrust", "Elevação Pélvica");
        map.put("deadlift unilateral", "Stiff Unilateral");
        map.put("remada na máquina convergente", "Remada na Máquina Convergente Unilateral");
        map.put("tríceps francês", "Extensão de Tríceps Overhead com Haltere a Duas Mãos");
        map.put("triceps frances", "Extensão de Tríceps Overhead com Haltere a Duas Mãos");
        map.put("tríceps coice unilateral com haltere", "Tríceps Coice Unilateral com Haltere (Dumbbell Kickback)");

        // --- Exercícios Clínicos & Reabilitação (IDs 311 - 330) ---
        map.put("descompressão lombo-pélvica", "Descompressão Lombo-Pélvica em Supino");
        map.put("descompressão lombar", "Descompressão Lombo-Pélvica em Supino");
        map.put("deslizamento neural femoral", "Deslizamento Neural do Nervo Femoral");
        map.put("neurodinâmica femoral", "Deslizamento Neural do Nervo Femoral");
        map.put("deslizamento neural ciático", "Deslizamento Neural do Nervo Ciático");
        map.put("neurodinâmica ciática", "Deslizamento Neural do Nervo Ciático");
        map.put("ativação escapular", "Libertação e Ativação Escapular com Banda");
        map.put("retração escapular", "Retração Escapular em Decúbito Ventral");
        map.put("ponte pélvica isométrica", "Ponte Pélvica com Isometria");
        map.put("basculação pélvica", "BASCULAÇÃO PÉLVICA EM SUPINO");
        map.put("extensão torácica rolo", "Extensão Torácica no Rolo (Foam Roller)");
        map.put("mobilidade 90/90", "Transição 90/90 de Anca");
        map.put("ativação vasto medial", "Ativação de Vasto Medial Unilateral");
        map.put("prancha joelhos", "Prancha Abdominal com Apoio de Joelhos");
        map.put("dorsiflexão passiva", "Dorsiflexão Passiva de Tornozelo");
        map.put("alongamento flexores anca", "Flexores da Anca");
        map.put("isquiotibiais em supino", "Alongamento Ativo de Isquiotibiais em Supino");
        map.put("clamshell 90", "Clamshell");
        map.put("rotação interna ombro", "Rotação Interna de Ombro com Elástico");
        map.put("press pallof isométrico", "Press Pallof Isométrico");
        map.put("quadrado lombar", "Alongamento do Quadrado Lombar em Cadeira");
        map.put("passar a agulha", "Thread the Needle em Quatro Apoios");
        map.put("thread the needle", "Thread the Needle em Quatro Apoios");
        map.put("estabilização lombar", "Estabilização Lombar");

        EXERCISE_MAP = Collections.unmodifiableMap(map);
    }

    public static final Map<String, java.util.Set<String>> GRUPO_MUSCULAR_KEYWORDS = Map.of(
            "PEITO", java.util.Set.of("peito", "supino", "crossover", "peck", "flex", "push-up", "push up", "dips", "chest"),
            "COSTAS", java.util.Set.of("costas", "dorsal", "remada", "puxada", "pull", "pulldown", "pullover"),
            "PERNAS", java.util.Set.of("pernas", "perna", "quadríceps", "quadriceps", "isquio", "gluteo", "glúteo", "agachamento", "leg", "coxa", "anca", "tornozelo", "gémeo", "gemeo", "thrust", "deadlift", "lunge"),
            "OMBROS", java.util.Set.of("ombro", "deltoide", "lateral", "desenvolvimento", "arnold", "press"),
            "BRAÇOS", java.util.Set.of("braço", "braco", "tríceps", "triceps", "bíceps", "biceps", "rosca", "curl"),
            "REABILITAÇÃO", java.util.Set.of("reabilitação", "reabilitacao", "descompressão", "descompressao", "neurodinamica", "escapular", "isometria", "dorsiflexão", "estabilização"),
            "MOBILIDADE", java.util.Set.of("mobilidade", "rotação", "90/90", "foam roller", "needle", "stretch", "cat cow"),
            "ALONGAMENTO", java.util.Set.of("alongamento", "flexores", "isquiotibiais", "pombo", "borboleta", "quadrado lombar")
    );

    public static final Map<String, java.util.Set<String>> GRUPO_ALVO_EXERCICIO_MOBILIDADE = Map.ofEntries(
            Map.entry("Knee-to-Wall", java.util.Set.of("PERNAS")),
            Map.entry("Cossack Squat Assistido", java.util.Set.of("PERNAS")),
            Map.entry("Y-W-T", java.util.Set.of("COSTAS", "OMBROS")),
            Map.entry("Book Opener Torácico", java.util.Set.of("COSTAS", "OMBROS")),
            Map.entry("Flexores da Anca", java.util.Set.of("PERNAS")),
            Map.entry("Alongamento borboleta", java.util.Set.of("PERNAS")),
            Map.entry("Alongamento do músculo grande dorsal", java.util.Set.of("COSTAS")),
            Map.entry("Walking Lunges with Reach", java.util.Set.of("PERNAS")),
            Map.entry("Frankenstein Walk", java.util.Set.of("PERNAS")),
            Map.entry("Thread the Needle em Quatro Apoios", java.util.Set.of("COSTAS", "OMBROS")),
            Map.entry("Transição 90/90 de Anca", java.util.Set.of("PERNAS"))
    );

    public static final Map<String, String> MOBILIDADE_ESPECIFICA_PARA_PATOLOGIA = Map.of(
            "Rotação Externa", "ombro",
            "Clamshell", "joelho",
            "Libertação e Ativação Escapular com Banda", "ombro",
            "Descompressão Lombo-Pélvica em Supino", "lombar",
            "Deslizamento Neural do Nervo Femoral", "lombar"
    );

    public static final Map<String, List<String>> FALLBACK_DICTIONARY;
    static {
        Map<String, List<String>> map = new LinkedHashMap<>();

        map.put("PEITO", List.of(
                "Bench Press Halters", "Supino Inclinado Barra", "Peck Deck", "Flexões",
                "Dumbbell Flyes", "Chest Press Bar", "Cruxifixo na polia baixa", "PullOver chest",
                "Flexões Diamond", "Supino Inclinado com Halteres em Banco 30º", "Crossover Low to High Pulley",
                "Chest Press Machine", "Svend Press com Discos", "Top-Down Crossover", "Flexões com Mãos Elevadas",
                "Chest Press Smith", "Decline Bench Bar", "Decline dumbbell press", "Supino declinado Maquina", "Bench Press Smith"
        ));

        map.put("COSTAS", List.of(
                "Puxada à Frente", "Remada Curvada", "Remada Unilateral", "Pulldown Corda",
                "Remada Baixa", "Pull-up com Pegada Neutra (Neutral Grip)", "Puxada Neutra", "Remada Cavalinho", "Face Pull Pronado",
                "Remada Serrote", "PullOver back", "Puxada Pega Aberta", "Puxada Unilateral na Polia com Apoio",
                "Remada Curvada com Halteres", "Remada T-Bar", "Remada Sentado com Pega Neutra na Máquina", "Remada Invertida",
                "Encolhimentos com Halteres", "Extensão Lombar na Máquina", "Hiperextensão Lombar",
                "Puxada ao Peito com Pegada Invertida", "Puxada Unilateral articulada", "Remada Meadows com Halter",
                "Remada no Banco Inclinado com Halteres", "Remada Pendlay", "Good Morning com Barra Z",
                "Extensão de Anca em Banco GHD", "Puxada Assistida (Pull-up Assistido)", "Remada Apoiada no Peito com Halteres", "Superman"
        ));

        map.put("PERNAS", List.of(
                "Agachamento Livre", "Leg Press 45", "Cadeira Extensora", "Mesa Flexora",
                "RDL", "Gémeos em Pé", "Lunge / Afundo", "Elevação Pélvica", "Agachamento Goblet",
                "Agachamento Búlgaro", "Glute Bridge", "Stiff Unilateral", "Lunge Reverso", "Lunge Lateral",
                "Step Up", "Cadeira Flexora em Pé", "Gémeos Sentado", "Good Morning", "Elevação Pélvica na Máquina",
                "Coice de Glúteo na Polia", "Coice de Glúteo na Máquina", "Abdução de Anca em Pé na Polia",
                "Adução de Anca em Pé na Polia", "Cadeira Adutora", "Cadeira Abdutora", "Agachamento Sumô", "Hack Squat", "Gémeos na maquina"
        ));

        map.put("OMBROS", List.of(
                "Desenvolvimento com Halteres", "Elevação Lateral", "Face Pull", "Elevação Frontal Halteres",
                "Arnold Press", "Elevação Lateral Unilateral Polia", "Elevação Lateral sentado", "Desenvolvimento Máquina",
                "Remada Alta com Barra", "Crucifixo Invertido na Polia Alta (Rear Delt Cable Fly)", "Encolhimentos com Barra",
                "Desenvolvimento Militar com Barra", "Landmine Press Unilateral", "Elevação Lateral no Banco Inclinado",
                "Elevação Lateral Y-Raise na Polia", "Crucifixo Invertido com Halteres no Banco", "Face Pull Unilateral na Polia com Pega em D",
                "Lateral Raise on the Pulley", "Elevação Lateral Unilateral Polia Inclinado", "Push Press"
        ));

        map.put("BRAÇOS", List.of(
                "Rosca Direta na Polia Baixa com Barra Reta", "Rosca Alternada com Halteres Sentado no Banco",
                "Rosca Martelo na Polia com Corda", "Rosca Concentrada Apoiada na Coxa com Haltere",
                "Extensão de Tríceps na Polia Alta com Barra V", "Extensão de Tríceps Overhead com Haltere a Duas Mãos",
                "Tríceps Testa com Barra Z no Banco Plano", "Tríceps Coice Unilateral com Haltere (Dumbbell Kickback)",
                "Mergulho entre Bancos com Peso Corporal"
        ));

        map.put("CORE", List.of(
                "Dead Bug", "Prancha Abdominal", "Bird Dog", "Prancha Lateral", "Dead Bug com Carga",
                "Prancha com Toque no Ombro", "Russian Twist", "Elevação de Pernas Suspenso", "Thruster",
                "Prancha RKC (Tensão Máxima)", "Bird Dog com Carga"
        ));

        map.put("CARDIO", List.of(
                "High Knees", "Skater Jumps", "Tuck Jump", "Shuttle Run", "Corrida em Intervalos (HIIT)",
                "Bear Crawl", "Escadas", "Eliptica", "Passadeira", "bicicleta", "Remo", "Ski Erg",
                "Air Bike", "Saltar Corda", "Jumping Jacks", "Double Unders (Corda)", "Box Jump", "Assault Bike Sprints"
        ));

        map.put("REABILITAÇÃO", List.of(
                "Clamshell", "Rotação Externa", "Bird Dog com Rotação", "Ponte Unipodal",
                "Wall Angels", "Mobilização do Tornozelo em Carga", "Ativação de Glúteo Médio em Decúbito Lateral",
                "Descompressão Lombo-Pélvica em Supino", "Deslizamento Neural do Nervo Femoral",
                "Ativação do Serrátil Anterior com Banda", "Estabilização Lombar", "Terminal Knee Extension (TKE)"
        ));

        map.put("MOBILIDADE", List.of(
                "Knee-to-Wall", "Inchworm com Extensão Torácica", "Agachamento Profundo com Rotação Torácica",
                "Transição 90/90 de Anca", "Thread the Needle em Quatro Apoios", "Spiderman Lunge com Dorsiflexão",
                "Cossack Squat Assistido", "Downward Dog para Cobra", "Book Opener Torácico",
                "Rocking Frog", "Circundução de Ombros com Bastão", "Windmill com Peso Corporal",
                "Shin Box Get-Up", "Mobilidade de Punhos em Quatro Apoios", "Bear Crawl Lento Controlado",
                "Agachamento com Rotação e Alcance (Overhead Reach)"
        ));

        map.put("ALONGAMENTO", List.of(
                "Flexores da Anca", "Alongamento borboleta", "Alongamento do músculo grande dorsal",
                "Walking Lunges with Reach", "Frankenstein Walk", "Isquiotibiais em Pé",
                "Alongamento  Peitoral ", "Alongamento de Flexores do Punho", "Alongamento de Trapézio",
                "Alongamento de Adutores", "Alongamento do Glúteo (Pombo)", "Alongamento do Quadrado Lombar em Cadeira",
                "Alongamento Ativo de Isquiotibiais em Supino", "Alongamento de Quadríceps Ajoelhado (Couch Stretch)"
        ));

        map.put("FINALIZADOR", List.of(
                "Burpees", "Kettlebell Swing", "Battle Rope", "Jump Squat",
                "Remo Curto Intervalado", "Circuito Metabólico AMRAP", "Sprint na Bike Estática"
        ));

        FALLBACK_DICTIONARY = Collections.unmodifiableMap(map);
    }
}