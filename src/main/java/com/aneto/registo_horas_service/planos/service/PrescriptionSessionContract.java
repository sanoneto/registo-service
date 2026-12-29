package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

final class PrescriptionSessionContract {
    private static final ObjectMapper JSON = new ObjectMapper();

    // Older clients rebuild the active entry with just its sets. Preserve only server-known
    // phase markers. check() still validates every set, transition and completed entry.
    static String retainProgress(String previous, String payload) {
        try {
            var old = JSON.readTree(previous);
            var markers = old.path("active").path("donePhases");
            if (!markers.isArray() || markers.isEmpty()) return payload;
            var next = JSON.readTree(payload);
            int size = old.path("completed").size();
            var target = next.path("completed").size() == size + 1
                    ? next.path("completed").path(size) : next.path("active");
            if (target instanceof com.fasterxml.jackson.databind.node.ObjectNode entry) {
                if (!entry.has("donePhases")) {
                    entry.set("donePhases", markers);
                    return next.toString();
                }
                for (var marker : markers) {
                    boolean retained = false;
                    for (var value : entry.path("donePhases")) retained |= marker.equals(value);
                    require(retained);
                }
            }
            return payload;
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("Sessão inválida.", ex);
        }
    }

    static JsonNode check(TrainingDay day, String previous, String payload) {
        return check(day, previous, payload, null);
    }

    static JsonNode check(TrainingDay day, String previous, String payload,
                          com.aneto.registo_horas_service.planos.dto.response.SessionGuide guide) {
        try {
            var old = JSON.readTree(previous);
            var next = JSON.readTree(payload);
            var past = old.path("completed");
            var completed = next.path("completed");
            require(past.isArray() && completed.isArray());
            int delta = completed.size() - past.size();
            require(delta >= -1 && delta <= 1);
            for (int i = 0; i < Math.min(past.size(), completed.size()); i++)
                require(past.get(i).equals(completed.get(i)));
            if (delta == 1) require(old.has("active") && !next.has("active")
                    && old.path("active").equals(completed.get(past.size())));
            if (delta == -1) {
                require(!old.has("active") && next.path("active").equals(past.get(past.size() - 1)));
                boolean partial = false;
                for (var entry : next.path("active").path("entries")) partial |= !entry.has("result");
                require(partial);
            }
            if (delta == 0 && !next.has("active")) {
                require(!old.has("active"));
                return null;
            }
            JsonNode entries = (delta == 1 ? completed.get(past.size()) : next.path("active")).path("entries");
            require(entries.isArray());
            int index = 0;
            for (var exercise : day.getExercises()) {
                for (int n = 1; n <= Integer.parseInt(exercise.getSets()); n++) {
                    var entry = entries.path(index++);
                    require(exercise.getName().equals(entry.path("name").textValue())
                            && entry.path("number").isInt() && entry.path("number").intValue() == n
                            && exercise.getReps().equals(entry.path("targetReps").textValue()));
                    var result = entry.path("result");
                    if (result.isMissingNode()) continue;
                    require("skipped".equals(result.path("status").textValue())
                            || ("recorded".equals(result.path("status").textValue())
                            && result.path("reps").isInt() && result.path("reps").intValue() >= 0 && result.path("reps").intValue() <= 200
                            && result.path("load").isTextual() && result.path("load").textValue().length() <= 16
                            && result.path("load").textValue().matches("([0-9]+([.,][0-9]+)?)?")));
                }
            }
            for (var entry : entries) {
                var result = entry.path("result");
                String load = result.path("load").asText("");
                if ("recorded".equals(result.path("status").asText()) && !load.isEmpty())
                    require(new java.math.BigDecimal(load.replace(',', '.')).compareTo(java.math.BigDecimal.valueOf(1500)) <= 0);
            }
            require(entries.size() == index);
            validatePhases(day, delta==1 ? completed.get(past.size()) : next.path("active"),guide);
            if (delta != 1) return null;
            // A partial closure remains resumable and must not count as a second exposure.
            for (var entry : entries) if (!entry.has("result")) return null;
            return entries;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Histórico inválido.");
        }
    }

    private static void validatePhases(TrainingDay day, JsonNode session,
                                       com.aneto.registo_horas_service.planos.dto.response.SessionGuide guide) {
        if (!session.has("donePhases")) return;
        var done = session.get("donePhases");
        require(guide != null && guide.version()==1 && done.isArray() && done.size() <= guide.phases().size());
        var seen = new java.util.HashSet<String>();
        for (var key : done) {
            require(key.isTextual() && seen.add(key.textValue()));
            var phase = guide.phases().stream().filter(p -> p.key().equals(key.textValue())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Fase desconhecida."));
            int offset=0;
            for (int i=0; i<day.getExercises().size(); i++) {
                int sets=Integer.parseInt(day.getExercises().get(i).getSets());
                if (phase.indices().contains(i)) {
                    for (int n=0; n<sets; n++) require(session.path("entries").path(offset+n).has("result"));
                }
                offset+=sets;
            }
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("A sessão não corresponde à prescrição ou ao histórico.");
    }
}
