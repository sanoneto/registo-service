package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingRights;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/training/rights")
public class TrainingRightsController {
    private final TrainingRights rights;
    private final TrainingExecutionAuthorization authorization;

    @GetMapping
    @PreAuthorize("hasAnyRole('USER','ESTAGIARIO')")
    public ResponseEntity<TrainingRights.Summary> balance(Authentication actor) {
        UUID client=UUID.fromString(authorization.requireIdentity(actor));
        if (!authorization.hasRole(actor,"USER") && !authorization.hasRole(actor,"ESTAGIARIO")) throw authorization.inaccessiblePlan();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rights.summary(client));
    }

    public record Limits(Integer maxActive,Integer maxMonthly,Integer regenerations) {}

    @PutMapping("/{client}/limits")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> configure(@PathVariable UUID client,@RequestBody Limits limits,Authentication actor) {
        authorization.requireIdentity(actor);
        if (!authorization.hasRole(actor,"ADMIN")) throw authorization.inaccessiblePlan();
        if (limits.regenerations()==null) throw new IllegalArgumentException("Indique as regenerações por aquisição.");
        rights.configure(client,limits.maxActive(),limits.maxMonthly(),limits.regenerations());
        return ResponseEntity.noContent().build();
    }
}
