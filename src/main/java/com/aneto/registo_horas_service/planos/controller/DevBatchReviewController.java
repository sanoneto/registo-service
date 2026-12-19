package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.DevBatchReviewService;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name="training.catalog.dev-batch",havingValue="true")
@RequestMapping("/api/v1/planos/exercicios/admin/dev-batch")
@RequiredArgsConstructor
public class DevBatchReviewController {
    private final DevBatchReviewService service;
    @GetMapping
    public List<DevBatchReviewService.Card> queue(Authentication actor){return service.queue(actor);}
    @PostMapping
    public List<ExerciseMetadataService.Entry> approve(@Valid @RequestBody DevBatchReviewService.Decision body, Authentication actor){
        return service.approve(body,actor);
    }
    @ExceptionHandler({OptimisticLockingFailureException.class,ResponseStatusException.class})
    @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> conflict(){return Map.of("message","O lote mudou ou contém fichas inelegíveis. Recarregue a fila.");}
}
