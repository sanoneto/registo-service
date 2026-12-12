package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.service.PlanoPagamentoService;
import lombok.RequiredArgsConstructor;
import com.aneto.registo_horas_service.planos.service.LegacyTrainingAccess;
import org.springframework.security.core.Authentication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/planosPagamento")
@RequiredArgsConstructor
public class PlanoPagamentoController {

    private final PlanoPagamentoService planoService;
    private final LegacyTrainingAccess access;

    @GetMapping("/socio/{noSocio}")
    public ResponseEntity<PlanoPagamentoDTO> getPlanoAtivoBySocio(@PathVariable String noSocio, Authentication actor) {
        access.requireMember(access.resolve(actor), noSocio);
        return planoService.buscarPlanoAtivo(noSocio)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}