package com.aneto.registo_horas_service.registoHoras.controller;

import com.aneto.registo_horas_service.registoHoras.dto.CommercialSettings;
import com.aneto.registo_horas_service.registoHoras.service.CommercialService;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/registos/commercial")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','ESPECIALISTA','ESTAGIARIO','USER')")
public class CommercialController {
    private final CommercialService service;

    @GetMapping
    public CommercialSettings read(Principal principal) throws JsonProcessingException {
        return service.read(principal.getName());
    }

    @PutMapping
    public CommercialSettings save(Principal principal, @Valid @RequestBody CommercialSettings data)
            throws JsonProcessingException {
        return service.save(principal.getName(), data);
    }
}
