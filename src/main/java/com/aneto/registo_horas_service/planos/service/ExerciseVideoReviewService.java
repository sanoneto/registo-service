package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseVideoReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExerciseVideoReviewService {
    public record Status(long exerciseId, String referenceHash, State state, Long revision, boolean blocked) {}

    private record Reference(long id, String hash) {}

    private final ExerciseRepository exercises;
    private final ExerciseVideoReviewRepository reviews;

    @Transactional(readOnly = true)
    public Map<Long, Status> statuses(Collection<Exercises> catalogue) {
        if (catalogue.isEmpty()) return Map.of();
        var ids = catalogue.stream().map(Exercises::getId).toList();
        var latest = reviews.latestFor(ids).stream().collect(Collectors.toMap(
                row -> new Reference(row.getExerciseId(), row.getReferenceHash()), Function.identity()));
        return catalogue.stream().collect(Collectors.toUnmodifiableMap(Exercises::getId, exercise -> {
            String hash = fingerprint(exercise.getVideoUrl());
            var review = latest.get(new Reference(exercise.getId(), hash));
            return status(exercise.getId(), hash, review);
        }));
    }

    @Transactional(readOnly = true)
    public List<Status> queue() {
        var priority = Set.of(31L, 120L, 69L, 326L);
        return statuses(exercises.findAll()).values().stream()
                .filter(row -> row.revision() != null || priority.contains(row.exerciseId()))
                .sorted(Comparator.<Status>comparingInt(row -> priority.contains(row.exerciseId()) ? 0 : row.blocked() ? 1 : 2)
                        .thenComparingLong(Status::exerciseId)).toList();
    }

    @Transactional(readOnly = true)
    public Status status(long exerciseId) {
        var exercise = requireExercise(exerciseId);
        return statuses(List.of(exercise)).get(exerciseId);
    }

    @Transactional(readOnly = true)
    public List<ExerciseVideoReview> history(long exerciseId) {
        requireExercise(exerciseId);
        return reviews.findByExerciseIdOrderByIdDesc(exerciseId);
    }

    @Transactional
    public Status record(long exerciseId, String expectedReference, Long expectedRevision, State decision,
                         String evidence, String actor) {
        var exercise = exercises.lockForVideoReview(exerciseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var current = statuses(List.of(exercise)).get(exerciseId);
        if (!current.referenceHash().equals(expectedReference) || !Objects.equals(current.revision(), expectedRevision)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A referência ou a revisão do vídeo mudou.");
        }
        if (current.blocked() && !decision.blocksPlayback() && decision != State.CONTENT_VERIFIED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Para desbloquear esta referência, confirme o conteúdo após a correcção.");
        }
        var written = reviews.save(new ExerciseVideoReview(exerciseId, expectedReference, decision, evidence, actor));
        return status(exerciseId, expectedReference, written);
    }

    private static Status status(long exerciseId, String hash, ExerciseVideoReview review) {
        State state = review == null ? State.PENDING : review.getState();
        return new Status(exerciseId, hash, state, review == null ? null : review.getId(), state.blocksPlayback());
    }

    private Exercises requireExercise(long id) {
        return exercises.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    static String fingerprint(String reference) {
        try {
            // Identity marker for the exact catalogue reference, not a credential or security signature.
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(Objects.toString(reference, "").trim().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
