package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.BodyTimeline;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/training/assessments/{subject}")
public class BodyTimelineController {
    private final BodyTimeline timeline;
    @GetMapping
    public ResponseEntity<BodyTimeline.Timeline> read(@PathVariable UUID subject,Authentication actor){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(timeline.read(subject,actor));
    }
    @PostMapping
    public int save(@PathVariable UUID subject, Authentication actor,@RequestBody BodyTimeline.Submission input){
        return timeline.save(subject,actor,input);
    }
}
