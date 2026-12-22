package com.aneto.registo_horas_service.faturas.controller;

import com.aneto.registo_horas_service.faturas.dto.BusinessInput;
import com.aneto.registo_horas_service.faturas.modelos.BusinessEntry;
import com.aneto.registo_horas_service.faturas.service.BusinessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/empresas/{company}/gestao")
public class BusinessController {
    private final BusinessService service;

    private boolean admin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    @GetMapping
    public org.springframework.http.ResponseEntity<List<BusinessEntry>> list(@PathVariable UUID company,
            @RequestParam(defaultValue="false") boolean suite, Authentication auth) {
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(service.list(company, UUID.fromString(auth.getName()), admin(auth), suite));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public BusinessEntry create(@PathVariable UUID company, @Valid @RequestBody BusinessInput input, Authentication auth) {
        return service.create(company, UUID.fromString(auth.getName()), admin(auth), input);
    }
}
