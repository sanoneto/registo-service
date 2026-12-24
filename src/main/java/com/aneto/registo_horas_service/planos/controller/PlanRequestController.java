package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@RestController
@RequestMapping({"/api/v1/planos", "/api/planos"})
@RequiredArgsConstructor
public class PlanRequestController {
    private final PlanoRepository plans;
    private final TrainingExecutionAuthorization authorization;
    private final TrainingExecutionService execution;
    private final AtomicLong revision = new AtomicLong();
    private final Set<DeferredResult<Void>> listeners = ConcurrentHashMap.newKeySet();

    public record QueueView(long revision, List<UUID> requests) {}

    @GetMapping("/especialistas")
    @PreAuthorize("hasAnyRole('USER','ESTAGIARIO')")
    public ResponseEntity<List<PlanoRepository.SpecialistChoice>> specialists(Authentication actor) {
        authorization.requireIdentity(actor);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(plans.eligibleSpecialists());
    }

    private void check(Authentication actor) {
        authorization.requireSpecialist(actor);
        if (!plans.eligibleSpecialist(UUID.fromString(actor.getName()))) throw authorization.inaccessiblePlan();
    }

    @GetMapping("/pedidos-gerais")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public ResponseEntity<QueueView> open(Authentication actor) {
        check(actor);
        var page = new QueueView(revision.get(), plans.openRequests());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    // Só sinaliza alterações. A leitura seguinte volta a validar identidade e direitos.
    @GetMapping("/pedidos-gerais/alteracoes")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public DeferredResult<Void> changes(@RequestParam long since, Authentication actor) {
        check(actor);
        var result = new DeferredResult<Void>(10000L, (Object) null);
        listeners.add(result);
        result.onCompletion(() -> listeners.remove(result));
        if (since != revision.get()) result.setResult(null);
        return result;
    }

    @PatchMapping("/{id}/atualizar-status")
    @PreAuthorize("hasRole('ESPECIALISTA')")
    public ResponseEntity<PlanoResponseDTO> claim(@PathVariable UUID id,
            @RequestBody Map<String,String> body, Authentication actor) {
        var assigned = execution.claim(id, body.get("estadoPedido"), actor);
        // O serviço transacional já confirmou a atribuição exclusiva.
        revision.incrementAndGet();
        listeners.forEach(result -> result.setResult(null));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(assigned);
    }
}
