package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.nio.file.*;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.persistence", havingValue = "true")
class DevPlanVideoController {
    private final TrainingExecutionAuthorization authorization;
    private final TrainingPlanService plans;
    private final ExerciseVideoService videos;

    @GetMapping("/api/v1/training/plan/{planId}/video/{exerciseId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<FileSystemResource> video(@PathVariable UUID planId, @PathVariable long exerciseId,
                                                     Authentication actor) {
        authorization.requirePlanRead(planId.toString(), actor);
        var status = plans.getStatusDoPlano(planId.toString());
        if (status == null || status.getPlano() == null || status.getPlano().getPlan() == null)
            return ResponseEntity.notFound().build();
        var reference = status.getPlano().getPlan().stream().flatMap(day -> day.getExercises().stream())
                .filter(ex -> Long.valueOf(exerciseId).equals(ex.getExerciseId()))
                .map(ex -> ex.getVideoUrl()).filter(java.util.Objects::nonNull)
                .map(url -> url.replaceFirst("^https://cdn[.]liveproact[.]com/", ""))
                .filter(url -> url.matches("exercicios/[A-Za-z0-9_-]+[.]mp4"))
                .findFirst().orElse(null);
        if (reference == null || videos.getCatalogItem(exerciseId)
                .filter(item -> item.videoState() == ExerciseVideoReview.State.CONTENT_VERIFIED)
                .filter(item -> ("http://127.0.0.1:1/" + reference).equals(item.videoUrl())
                        || ("https://cdn.liveproact.com/" + reference).equals(item.videoUrl()))
                .isEmpty()) return ResponseEntity.notFound().build();
        var file = Path.of("/opt/plan-videos", reference.substring("exercicios/".length()));
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.valueOf("video/mp4"))
                .header("Cross-Origin-Resource-Policy", "same-origin").body(new FileSystemResource(file));
    }
}
