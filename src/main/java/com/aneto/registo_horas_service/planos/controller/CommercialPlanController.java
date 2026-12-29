package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.CommercialPlanLookup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/planos/comercial")
public class CommercialPlanController {
    private final CommercialPlanLookup lookup;

    public record Search(@NotBlank @Size(max = 255) String username) {}

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/pesquisa")
    public ResponseEntity<List<CommercialPlanLookup.Summary>> search(@Valid @RequestBody Search input,
                                                                     Authentication actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(lookup.search(actor, input.username()));
    }
}
