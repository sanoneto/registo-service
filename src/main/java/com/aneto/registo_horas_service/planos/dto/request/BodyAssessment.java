package com.aneto.registo_horas_service.planos.dto.request;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

public record BodyAssessment(boolean confirmed, List<Reading> readings, boolean professionalConfirmed) {
    public enum Method { INBODY, TANITA, BIA, SKINFOLD, DXA, UNKNOWN }
    public enum Source { DOCUMENT, CALCULATED, DECLARED, CORRECTED }
    public enum Observation { POSTURE, FUNCTION, ASYMMETRY, VALGUS, LORDOSIS, KYPHOSIS, MOBILITY }
    public record Entry(String code, Double value, Source source) {}
    public record Reading(LocalDate date, Method method, List<Entry> entries, Set<Observation> observations) {}
    // Fixed units per code. No document text, URLs, filenames or arbitrary annotations.
    private static final Map<String,Integer> MAX = Map.ofEntries(
            Map.entry("weightKg", 500),
            Map.entry("heightCm", 270),
            Map.entry("bodyFat", 100),
            Map.entry("fatKg", 500),
            Map.entry("bmi", 150),
            Map.entry("muscle", 500),
            Map.entry("skeletal", 500),
            Map.entry("lean", 500),
            Map.entry("visceral", 100),
            Map.entry("area", 1000),
            Map.entry("water", 500),
            Map.entry("waterKg", 500),
            Map.entry("waterPct", 100),
            Map.entry("bmr", 9000),
            Map.entry("waist", 350),
            Map.entry("hip", 350),
            Map.entry("chest", 350),
            Map.entry("neck", 150),
            Map.entry("grip", 200),
            Map.entry("sit", 100),
            Map.entry("balance", 600),
            Map.entry("armL", 300),
            Map.entry("armLeanL", 250),
            Map.entry("armMuscleL", 250),
            Map.entry("armFatL", 250),
            Map.entry("armPctL", 100),
            Map.entry("armR", 300),
            Map.entry("armLeanR", 250),
            Map.entry("armMuscleR", 250),
            Map.entry("armFatR", 250),
            Map.entry("armPctR", 100),
            Map.entry("legL", 300),
            Map.entry("legLeanL", 250),
            Map.entry("legMuscleL", 250),
            Map.entry("legFatL", 250),
            Map.entry("legPctL", 100),
            Map.entry("legR", 300),
            Map.entry("legLeanR", 250),
            Map.entry("legMuscleR", 250),
            Map.entry("legFatR", 250),
            Map.entry("legPctR", 100),
            Map.entry("thighL", 300),
            Map.entry("thighR", 300),
            Map.entry("calfL", 300),
            Map.entry("calfR", 300),
            Map.entry("trunk", 300),
            Map.entry("trunkLean", 250),
            Map.entry("trunkMuscle", 250),
            Map.entry("trunkFat", 250),
            Map.entry("trunkPct", 100));

    public static boolean validTarget(String code, double value) {
        return code != null && MAX.containsKey(code) && Double.isFinite(value)
                && value > 0 && value <= MAX.get(code) && (!code.equals("bodyFat") || value < 100);
    }

    public void validate() {
        require(confirmed && readings != null && !readings.isEmpty() && readings.size() <= 20);
        LocalDate previous = null;
        for (var r : readings) {
            require(r != null && r.method() != null && r.entries() != null && r.observations() != null
                    && !r.observations().stream().anyMatch(Objects::isNull)
                    && (!r.entries().isEmpty() || !r.observations().isEmpty()) && r.entries().size() <= MAX.size());
            require(r.date() == null ? readings.size() == 1 : r.date().getYear() >= 1900
                    && !r.date().isAfter(LocalDate.now(ZoneId.of("Europe/Lisbon")))
                    && (previous == null || r.date().isBefore(previous)));
            previous = r.date();
            var values = new HashMap<String,Double>();
            for (var e : r.entries()) {
                require(e != null && e.code() != null && MAX.containsKey(e.code()) && e.source() != null
                        && e.value() != null && Double.isFinite(e.value()) && e.value() <= MAX.get(e.code())
                        && e.value() >= 0 && (e.value() > 0 || Set.of("balance","sit","grip").contains(e.code()))
                        && values.putIfAbsent(e.code(),e.value()) == null);
            }
            require(values.getOrDefault("bodyFat",0d) < 100);
            Double w=values.get("weightKg"), h=values.get("heightCm"), f=values.get("fatKg");
            if (w == null) continue;
            for (var v : values.entrySet())
                if (Set.of("weightKg","fatKg","muscle","skeletal","lean","waterKg","armLeanL","armMuscleL","armFatL","armLeanR","armMuscleR","armFatR","legLeanL","legMuscleL","legFatL","legLeanR","legMuscleR","legFatR","trunkLean","trunkMuscle","trunkFat").contains(v.getKey())) require(v.getValue() <= w);
            if (h != null && values.containsKey("bmi")) require(Math.abs(w/Math.pow(h/100,2)-values.get("bmi")) <= .5);
            if (f != null && values.containsKey("bodyFat")) require(Math.abs(w*values.get("bodyFat")/100-f) <= .75);
            if (f != null && values.containsKey("lean")) require(Math.abs(f+values.get("lean")-w) <= 1);
        }
    }

    public String guidance() {
        var current = readings.getFirst();
        if (!current.observations().isEmpty() || current.entries().stream().anyMatch(e ->
                Set.of("balance","sit","grip").contains(e.code())))
            return " · Rever os achados funcionais com o especialista antes da execução. Não substituem a triagem.";
        return " · Acompanhar a evolução com avaliações comparáveis. A composição corporal não determina a carga.";
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Confirme as datas, unidades e valores da avaliação corporal.");
    }
}
