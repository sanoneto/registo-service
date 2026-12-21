package com.aneto.registo_horas_service.registoHoras.controller;

import com.aneto.registo_horas_service.registoHoras.HoursScope;
import com.aneto.registo_horas_service.registoHoras.dto.BusinessHours.*;
import com.aneto.registo_horas_service.registoHoras.service.BusinessHoursService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.*;

@RestController
@RequestMapping("/api/registos/companies")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','ESPECIALISTA','ESTAGIARIO','USER')")
public class BusinessHoursController {
    private final BusinessHoursService service;
    private UUID actor() { return UUID.fromString(HoursScope.current().id()); }

    @GetMapping
    public List<Company> list() { return service.visible(actor()); }

    @GetMapping("/{company}")
    public Summary summary(@PathVariable UUID company) { return service.read(actor(),company); }

    @PostMapping("/{company}/projects")
    public void project(@PathVariable UUID company,@Valid @RequestBody Project data) {
        service.project(actor(),company,data);
    }

    @PostMapping("/{company}/entries")
    public void entry(@PathVariable UUID company,@Valid @RequestBody Entry data) {
        service.log(actor(),company,data);
    }
}
