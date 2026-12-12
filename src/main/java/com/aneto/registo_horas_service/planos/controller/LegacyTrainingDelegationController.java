package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation;
import com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository;
import com.aneto.registo_horas_service.planos.service.LegacyTrainingAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/registros-treino/delegacoes")
@RequiredArgsConstructor
public class LegacyTrainingDelegationController {
    private final LegacyTrainingAccess access;
    private final LegacyTrainingDelegationRepository repository;

    public record Assignment(UUID professional, UUID practitioner, String operation, Instant revokedAt,
                             boolean eligible) {}

    public record Decision(Boolean active, String evidenceReference) {}

    @GetMapping
    @Transactional(readOnly = true)
    public List<Assignment> list(Authentication actor) {
        access.requireAdministrator(actor);
        return repository.review().stream()
                .map(row -> new Assignment(row.getProfessional(), row.getPractitioner(), row.getOperation(),
                        row.getRevokedAt(), row.getEligible()))
                .toList();
    }

    @PutMapping("/{professional}/{practitioner}/{operation}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void decide(@PathVariable UUID professional, @PathVariable UUID practitioner,
                       @PathVariable Operation operation, @RequestBody Decision request, Authentication actor) {
        UUID administrator = access.requireAdministrationIdentity(actor);
        if (professional.equals(practitioner) || request.active() == null || request.evidenceReference() == null
                || !request.evidenceReference().matches("[A-Za-z0-9][A-Za-z0-9._/-]{2,119}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Referência de evidência inválida.");
        }
        int changed;
        if (request.active()) {
            if (!repository.eligiblePair(professional, practitioner)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Atribuição sem contas activas e inequívocas.");
            }
            changed = repository.grant(professional, practitioner, operation.name());
        } else {
            changed = repository.revoke(professional, practitioner, operation.name());
        }
        if (changed != 0) {
            repository.recordDecision(administrator, professional, practitioner, operation.name(), request.active(),
                    request.evidenceReference());
        }
    }
}
