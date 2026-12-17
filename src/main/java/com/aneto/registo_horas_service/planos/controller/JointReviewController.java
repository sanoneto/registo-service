package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.JointReviewService;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name="training.catalog.dev-batch",havingValue="true")
@RequestMapping("/api/v1/planos/exercicios/admin/dev-batch/joint")
@lombok.RequiredArgsConstructor
public class JointReviewController {
    private final JointReviewService service;

    @GetMapping
    public List<JointReviewService.Card> queue(Authentication actor){
        return service.queue(actor);
    }

    @PostMapping
    public List<ExerciseMetadataService.Entry> approve(@jakarta.validation.Valid @RequestBody JointReviewService.Decision body,Authentication actor){
        return service.approve(body,actor);
    }
}
