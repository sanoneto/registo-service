package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/planos/exercicios/admin/video-review")
public class ExerciseAssociationController {
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseRepository exercises;
    private final ExerciseVideoReviewService videos;
    private final ExerciseCatalogChangeRepository changes;
    private final ExerciseVideoService cache;
    private final ObjectMapper json;
    public record Change(@NotBlank String expected,Long revision,@NotBlank String reference,
                         @NotBlank @Size(max=300) String reason){}
    @PostMapping("/{id}/association")
    @Transactional
    public ExerciseVideoReviewService.Status bind(@PathVariable long id,@Valid @RequestBody Change body,Authentication actor){
        authorization.requireSpecialist(actor);
        String reviewer=authorization.requireIdentity(actor);
        String key=ExerciseVideoMapper.key(body.reference());
        if(key.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Referência inválida");
        var exercise=exercises.lockForVideoReview(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        var current=videos.status(id);
        if(!current.referenceHash().equals(body.expected()) || !Objects.equals(current.revision(),body.revision())
           || key.equals(ExerciseVideoMapper.key(exercise.getVideoUrl())))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Referência desatualizada ou inalterada");
        var snapshot=json.createObjectNode().put("previous",exercise.getVideoUrl()).put("reference",body.reference())
                .put("previousHash",current.referenceHash());
        if(exercises.updateVideoReference(id,exercise.getVideoUrl(),body.reference())!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"A referência mudou.");
        var next=videos.status(id);
        if(next.blocked())throw new ResponseStatusException(HttpStatus.CONFLICT,"Demonstração bloqueada");
        var result=videos.record(id,next.referenceHash(),next.revision(),ExerciseVideoReview.State.PENDING,
                "Nova associação para revisão. "+body.reason().strip(),reviewer);
        changes.save(new ExerciseCatalogChange(id,reviewer,"VIDEO_ASSOCIATION",body.reason().strip(),
                snapshot.put("videoRevision",result.revision())));
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization(){
                @Override public void afterCommit(){cache.evictCache(exercise.getName());}
            });
        return result;
    }
}