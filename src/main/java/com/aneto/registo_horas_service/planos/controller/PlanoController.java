package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import com.aneto.registo_horas_service.planos.service.PlanLifecycleService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping({"/api/v1/planos", "/api/planos"})
@RequiredArgsConstructor
public class PlanoController {

    private final PlanLifecycleService lifecycle;
    private final PlanoService planoService;
    private final TrainingExecutionService execution;
    private final TrainingExecutionAuthorization authorization;

    @PreAuthorize("hasRole('ESPECIALISTA')")
    @GetMapping(value="/{id}/historico", produces="application/json")
    public ResponseEntity<String> historicalTraining(@PathVariable UUID id, Authentication actor) {
        String reader = authorization.requireIdentity(actor);
        if (!authorization.hasRole(actor, "ESPECIALISTA")) throw authorization.inaccessiblePlan();
        UUID uuid;
        try {
            uuid = UUID.fromString(reader);
        } catch (IllegalArgumentException ex) {
            throw authorization.inaccessiblePlan();
        }
        String days = planoService.historicalTraining(uuid, id).orElseThrow(authorization::inaccessiblePlan);
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(days);
    }

    @PreAuthorize("hasAnyRole('ADMIN','ESPECIALISTA')")
    @PostMapping("/{id}/ativar")
    public ResponseEntity<Void> activate(@PathVariable UUID id, Authentication actor,
                                         @RequestBody(required=false) Activation request) {
        if (request == null) lifecycle.activate(id,actor);
        else if (request.start()!=null || request.weeks()!=null) {
            var weeks=request.weeks();
            if(request.end()!=null || weeks==null || !weeks.isIntegralNumber() || !weeks.canConvertToInt())
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
            lifecycle.activateForWeeks(id,request.start(),weeks.intValue(),actor);
        } else lifecycle.activateWithEnd(id,request.end(),actor);
        return ResponseEntity.noContent().build();
    }

    public record Activation(java.time.LocalDate start, com.fasterxml.jackson.databind.JsonNode weeks, java.time.LocalDate end) {}
    public record TrainingEnd(java.time.LocalDate end) {}

    @PreAuthorize("hasAnyRole('ADMIN','ESPECIALISTA')")
    @PostMapping("/{id}/validade-treino")
    public ResponseEntity<Void> defineTrainingEnd(@PathVariable UUID id, @RequestBody TrainingEnd request,
                                                   Authentication actor) {
        lifecycle.defineTrainingEnd(id,request.end(),actor);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping
    public ResponseEntity<Page<PlanoResponseDTO>> getPlanos(
            @RequestParam(required = false) String nomeAluno,
            @RequestParam(required = false, name = "estadoPlano") String estadoPlanoStr,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, Authentication auth
    ) {
        String principal = authorization.requireIdentity(auth);
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id"));
        Page<PlanoResponseDTO> result = planoService.listAllOrName(nomeAluno, estadoPlanoStr, pageable,
                authorization.hasRole(auth, "ADMIN"), authorization.hasRole(auth, "ESPECIALISTA"),
                principal);
        lifecycle.describe(result.getContent(),auth);
        if (!authorization.hasRole(auth, "ADMIN")) {
            result.getContent().stream().filter(p -> !p.isResponsavel()).forEach(p -> p.setLink(null));
        }
        return ResponseEntity.ok(result);
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA', 'ESTAGIARIO', 'USER')")
    @GetMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> getPlanoById(@PathVariable UUID id, Authentication actor) {
        return ResponseEntity.ok(authorization.requirePlanRead(id.toString(), actor));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PutMapping("/{id}")
    public ResponseEntity<PlanoResponseDTO> updatePlano(
            @PathVariable UUID id, @RequestBody PlanoRequestDTO requestDTO, Authentication authentication) {
        return ResponseEntity.ok(execution.updateMetadata(id, requestDTO, authentication));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePlano(@PathVariable UUID id, Authentication actor) {
        execution.delete(id, actor);
        return ResponseEntity.noContent().build();
    }


    @PreAuthorize("hasAnyRole('ADMIN', 'ESPECIALISTA')")
    @PostMapping("/{id}/reativar")
    public ResponseEntity<PlanoResponseDTO> reativarPlano(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "1") int meses, Authentication authentication
    ) {
        return ResponseEntity.ok(execution.reactivate(id, meses, authentication));
    }
}
