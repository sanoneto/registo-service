package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.service.PlanRequestReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/training/plan/{planId}")
@RequiredArgsConstructor
public class PlanRequestReviewController {
    private final PlanRequestReviewService review;

    public record ReturnRequest(String feedback) {}

    @GetMapping("/pedido")
    @PreAuthorize("hasAnyRole('USER','ESTAGIARIO','ESPECIALISTA')")
    public ResponseEntity<UserProfileRequest> questionnaire(@PathVariable UUID planId, Authentication actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(review.read(planId, actor));
    }

    @PostMapping("/devolver")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void returnForChanges(@PathVariable UUID planId, @RequestBody ReturnRequest request, Authentication actor) {
        review.returnForChanges(planId, request.feedback(), actor);
    }

    @PutMapping("/pedido")
    @PreAuthorize("hasAnyRole('USER','ESTAGIARIO')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resubmit(@PathVariable UUID planId, @RequestBody UserProfileRequest profile, Authentication actor) {
        review.resubmit(planId, profile, actor);
    }
}
