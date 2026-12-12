package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.mapper.PlanoPagamentoMapper;
import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import com.aneto.registo_horas_service.planos.modelos.PrecoPT;
import com.aneto.registo_horas_service.planos.repository.PlanoPagamentoRepository;

import com.aneto.registo_horas_service.planos.repository.PrecoPtRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PlanoPagamentoService {

    private static final Pattern PACK_AULAS_PATTERN = Pattern.compile("(\\d+)\\s*x", Pattern.CASE_INSENSITIVE);

    private final PlanoPagamentoRepository repository;
    private final PlanoPagamentoMapper mapper;
    private final PrecoPtRepository precoPtRepository;

    public Optional<PlanoPagamentoDTO> buscarPlanoAtivo(String noSocio) {
        if (noSocio == null || noSocio.isBlank()) {
            return Optional.empty();
        }

        return repository.findFirstByNoSocioOrderByIdDesc(noSocio.trim())
                .map(plano -> {
                    PlanoPagamentoDTO dto = mapper.toPlanoPagamentoDTO(plano);
                    if (dto.getRegistosTreino() != null) {
                        dto.setRegistosTreino(dto.getRegistosTreino().stream()
                                .filter(registo -> plano.getNoSocio().equals(registo.getNoSocio())).toList());
                    }
                    if (dto.getAulasPack() <= 0) {
                        dto.setAulasPack(resolverAulasPack(plano));
                    }
                    return dto;
                });
    }

    private int resolverAulasPack(PlanoPagamento plano) {
        if (plano.getAulasPack() > 0) {
            return plano.getAulasPack();
        }

        if (plano.getPackName() != null && !plano.getPackName().isBlank()) {
            Matcher matcher = PACK_AULAS_PATTERN.matcher(plano.getPackName());
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        }

        return 0;
    }
}
