package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.mapper.PlanoPagamentoMapper;
import com.aneto.registo_horas_service.planos.repository.PlanoPagamentoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PlanoPagamentoService {

    private final PlanoPagamentoRepository repository;

    private final PlanoPagamentoMapper mapper; // Injeta o mapper

    public Optional<PlanoPagamentoDTO> buscarPlanoAtivo(String noSocio) {
        return repository.findFirstByNoSocioOrderByIdDesc(noSocio)
                .map(mapper::toPlanoPagamentoDTO); // Usa o mapper
    }
}