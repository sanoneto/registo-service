package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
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
import java.util.*;
import java.util.regex.Pattern;

@RestController
@RequiredArgsConstructor
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.persistence", havingValue = "true")
@PreAuthorize("isAuthenticated()")
class DevPlanVideoController {
    private final TrainingExecutionAuthorization authorization;
    private final TrainingPlanService plans;
    private final ExerciseRepository catalogue;
    private final ExerciseVideoReviewService reviews;
    private static final Pattern YOUTUBE=Pattern.compile("https://(?:www[.])?youtube[.]com/(?:watch[?]v=|shorts/|embed/)([a-zA-Z0-9_-]{11})");
    private static final Pattern FILE=Pattern.compile("(?:(?:https://cdn[.]liveproact[.]com|http://127[.]0[.]0[.]1:1)/)?exercicios/([\\p{L}0-9_-]+[.]mp4)");

    static String key(String raw) {
        if(raw==null)return null;
        var yt=YOUTUBE.matcher(raw);
        if(yt.matches())return "yt:"+yt.group(1);
        var file=FILE.matcher(raw);
        return file.matches()?file.group(1):null;
    }

    static Optional<Exercises> resolve(TrainingExercise ex,List<Exercises> rows) {
        var ref=key(ex.getVideoUrl());
        if(ref==null||ex.getName()==null||ex.getName().isBlank())return Optional.empty();
        var matches=rows.stream().filter(r->ex.getExerciseId()==null||ex.getExerciseId().equals(r.getId()))
                .filter(r->r.getName()!=null && ex.getName().strip().equalsIgnoreCase(r.getName().strip()))
                .filter(r->ref.equals(key(r.getVideoUrl()))).toList();
        return matches.size()==1?Optional.of(matches.getFirst()):Optional.empty();
    }

    @GetMapping("/api/v1/training/plan/{planId}/demonstration/{day}/{index}")
    public ResponseEntity<?> demonstration(@PathVariable UUID planId,@PathVariable int day,@PathVariable int index,
            @RequestParam String fingerprint, Authentication actor) throws java.security.NoSuchAlgorithmException {
        authorization.requirePlanRead(planId.toString(),actor);
        var status=plans.getStatusDoPlano(planId.toString());
        var days=status==null||status.getPlano()==null?null:status.getPlano().getPlan();
        if(days==null||day<0||day>=days.size()||days.get(day)==null)return ResponseEntity.notFound().build();
        var exercises=days.get(day).getExercises();
        if(exercises==null||index<0||index>=exercises.size()||exercises.get(index)==null)return ResponseEntity.notFound().build();
        var ex=exercises.get(index);
        var input=Objects.toString(ex.getName(),"")+"\n"+Objects.toString(ex.getVideoUrl(),"");
        var hash=java.security.MessageDigest.getInstance("SHA-256").digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if(!HexFormat.of().formatHex(hash).equals(fingerprint))return ResponseEntity.status(409).build();
        return serve(ex,false);
    }

    @GetMapping("/api/v1/training/plan/{planId}/video/{exerciseId}")
    public ResponseEntity<?> video(@PathVariable UUID planId,@PathVariable long exerciseId,Authentication actor) {
        authorization.requirePlanRead(planId.toString(),actor);
        var status=plans.getStatusDoPlano(planId.toString());
        if(status==null||status.getPlano()==null||status.getPlano().getPlan()==null)return ResponseEntity.notFound().build();
        var items=status.getPlano().getPlan().stream().filter(d->d!=null&&d.getExercises()!=null)
                .flatMap(d->d.getExercises().stream()).filter(ex->ex!=null&&Long.valueOf(exerciseId).equals(ex.getExerciseId())).toList();
        if(items.isEmpty()||items.stream().map(TrainingExercise::getVideoUrl).distinct().count()!=1)return ResponseEntity.notFound().build();
        return serve(items.getFirst(),true);
    }

    private ResponseEntity<?> serve(TrainingExercise ex,boolean verifiedOnly) {
        var rows=catalogue.findAll();
        var item=resolve(ex,rows);
        if(item.isEmpty())return ResponseEntity.status(409).build();
        var review=reviews.status(item.get().getId());
        var ref=key(item.get().getVideoUrl());
        if(verifiedOnly && review.state()!=State.CONTENT_VERIFIED)return ResponseEntity.notFound().build();
        if(review.state()==State.UNAVAILABLE)return ResponseEntity.notFound().build();
        if(review.blocked() || (review.state()!=State.CONTENT_VERIFIED &&
                rows.stream().filter(r->ref.equals(key(r.getVideoUrl()))).limit(2).count()>1))
            return ResponseEntity.status(409).build();
        var ok=ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Cross-Origin-Resource-Policy","same-origin")
                .header("X-Content-Type-Options","nosniff");
        if(ref.startsWith("yt:"))return ok.contentType(MediaType.APPLICATION_JSON).body(Map.of("youtube",ref.substring(3)));
        var file=Path.of("/opt/plan-videos",ref);
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return ResponseEntity.notFound().build();
        return ok.contentType(MediaType.valueOf("video/mp4")).body(new FileSystemResource(file));
    }
}
