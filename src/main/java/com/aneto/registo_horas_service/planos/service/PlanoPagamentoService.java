package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.mapper.PlanoPagamentoMapper;
import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import com.aneto.registo_horas_service.planos.repository.PlanoPagamentoRepository;

import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import static com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO.EstadoPack.*;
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
    private final TreinoRepository records;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
                    int acquired = resolverAulasPack(plano);
                    dto.setAulasPack(acquired);
                    long used = records.sumUsedLessons(plano.getId());
                    long available = Math.max(0, acquired - used);
                    dto.setSaldoAulas(!"PACK".equalsIgnoreCase(plano.getTipoPack())
                            ? new PlanoPagamentoDTO.SaldoAulas(null, used, null, ILIMITADO)
                            : acquired <= 0 ? new PlanoPagamentoDTO.SaldoAulas(null, used, null, INDETERMINADO)
                            : new PlanoPagamentoDTO.SaldoAulas(acquired, used, available, available == 0 ? ESGOTADO : ATIVO));
                    return dto;
                });
    }

    public static int resolverAulasPack(PlanoPagamento plano) {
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
