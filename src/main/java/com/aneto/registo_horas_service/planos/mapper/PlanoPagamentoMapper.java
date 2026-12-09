package com.aneto.registo_horas_service.planos.mapper;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mapper(componentModel = "spring")
public interface PlanoPagamentoMapper {

    Pattern PACK_AULAS_PATTERN = Pattern.compile("(\\d+)\\s*x", Pattern.CASE_INSENSITIVE);

    PlanoPagamentoDTO toPlanoPagamentoDTO(PlanoPagamento planoPagamento);

    PlanoPagamento toPlanoPagamento(PlanoPagamentoDTO planoPagamentoDTO);

    @Mapping(target = "id", ignore = true)
    void updatePlanoFromDto(PlanoPagamentoDTO dto, @MappingTarget PlanoPagamento entity);

    @AfterMapping
    default void preencherAulasPackSeZero(PlanoPagamento source, @MappingTarget PlanoPagamentoDTO target) {
        if (target != null && target.getAulasPack() <= 0 && source != null && source.getPackName() != null) {
            Matcher matcher = PACK_AULAS_PATTERN.matcher(source.getPackName());
            if (matcher.find()) {
                target.setAulasPack(Integer.parseInt(matcher.group(1)));
            }
        }
    }
}