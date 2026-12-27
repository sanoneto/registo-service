package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.HybridReview;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse.Week;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.time.DayOfWeek;
import java.util.*;

final class FitnessRoutes {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String,String> HASHES = Map.of(
        "P7", "6aed9dcfae8f3b098bf0f2b308c40ad0b4c248e9440895764c3fe4dd1339f70b",
        "P8", "0c0f416ec60f69039cc8aff43c3e031d0356580793223879dad72349fa92e3aa");
    private final Map<String,Approved> enabled = new HashMap<>();
    private final JsonNode media;
    private final ExerciseRepository catalogue;
    private final ExerciseVideoReviewService reviews;

    FitnessRoutes(String selection, ExerciseRepository catalogue, ExerciseVideoReviewService reviews) {
        this.catalogue = catalogue;
        this.reviews = reviews;
        media = read("media", "339e178f8c185f1279f2a524a411d6f3f65a61618d55c89910f2a30206c60882");
        for (String id : selection.split(",", -1)) {
            if (!HASHES.containsKey(id) || enabled.containsKey(id)) throw new IllegalArgumentException("Invalid Fitness route");
            var node = read("fitness-" + id.substring(1), HASHES.get(id));
            enabled.put(id, new Approved(id, JSON.convertValue(node.required("plan"), Plan.class),
                JSON.convertValue(node.required("seconds"), JSON.getTypeFactory().constructMapType(EnumMap.class,DayOfWeek.class,Integer.class)),
                List.of(JSON.convertValue(node.required("weeks").required("READY"), Week[].class))));
        }
    }

    private static JsonNode read(String name, String hash) {
        try (var stream = FitnessRoutes.class.getResourceAsStream("/fitness/" + name + ".json")) {
            byte[] data = Objects.requireNonNull(stream).readAllBytes();
            if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).equals(hash))
                throw new IllegalStateException("Fitness snapshot mismatch");
            return JSON.readTree(data);
        } catch (Exception ex) { throw new IllegalStateException("Cannot verify " + name, ex); }
    }

    static ResponseStatusException denied(String code) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, code);
    }

    record Approved(String id, Plan plan, Map<DayOfWeek,Integer> seconds, List<Week> weeks) {
        Set<Long> ids() {
            var ids = new TreeSet<Long>();
            plan.sessions().forEach(s -> s.blocks().forEach(b -> b.items().forEach(i -> ids.add(i.dose().exerciseId()))));
            return ids;
        }
        void verify(Result result, HybridReview review) {
            if (!plan.equals(result.plan()) || !result.issues().isEmpty() || !seconds.equals(result.sessionSeconds())
                    || review == null || !weeks.equals(review.weeks()))
                throw denied("FITNESS_PRESCRIPTION_MISMATCH");
        }
    }

    Set<Long> ids() { return enabled.values().stream().flatMap(a -> a.ids().stream()).collect(java.util.stream.Collectors.toUnmodifiableSet()); }

    Approved require(String id) {
        var route = enabled.get(id);
        if (route == null) throw denied("FITNESS_ROUTE_NOT_APPLICABLE");
        return route;
    }

    boolean contains(Plan plan) { return enabled.values().stream().anyMatch(a -> a.plan().equals(plan)); }

    Approved select(Context context, RecoveryPolicy.State recovery) {
        var route = enabled.get(context.experience() == Level.MODERATE ? "P7" : context.experience() == Level.HIGH ? "P8" : "");
        if (route == null || (FitnessScope.active() && route != FitnessScope.current()) || !"nasm_hipertrofia".equals(context.protocolId()) || context.readiness().goal()!=Goal.HYPERTROPHY
                || context.recovery()!=Recovery.NORMAL || recovery!=RecoveryPolicy.State.READY
                || !context.highEffortIds().isEmpty() || !Objects.equals(context.preferredFrequency(),3))
            throw denied("FITNESS_ROUTE_NOT_APPLICABLE");
        return route;
    }

    void verifyMedia(Approved route) {
        var ids = route.ids();
        var rows = catalogue.findAllById(ids);
        var statuses = reviews.statuses(rows);
        if (rows.size()!=ids.size()) throw denied("FITNESS_CATALOG_INCOMPLETE");
        for (var row : rows) {
            var id = row.getId();
            var sha = media.path(id.toString()).asText("");
            var status = statuses.get(id);
            if (row.isArchived() || sha.isEmpty() || !("/api/v1/planos/studio-media/"+id+"/"+sha).equals(row.getVideoUrl())
                    || status == null || status.blocked() || status.state()!=ExerciseVideoReview.State.CONTENT_VERIFIED)
                throw denied("FITNESS_MEDIA_MISMATCH");
        }
    }
}