package com.aneto.registo_horas_service.planos.mapper;

import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Mapper(componentModel = "spring")
public interface PlanoMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataCreate", ignore = true)
    @Mapping(target = "dataUpdate", ignore = true)
    @Mapping(target = "dataFechado", ignore = true)
    Plano toEntity(PlanoRequestDTO requestDTO);

    // Mapeamentos explícitos para garantir que o Jackson receba Strings puras
    @Mapping(target = "id", source = "id", qualifiedByName = "uuidToString")
    @Mapping(target = "estadoPlano", source = "estadoPlano", qualifiedByName = "enumToString")
    @Mapping(target = "estadoPedido", source = "estadoPedido", qualifiedByName = "enumToString")
    @Mapping(target = "dataCreate", source = "dataCreate", qualifiedByName = "dateToString")
    @Mapping(target = "dataUpdate", source = "dataUpdate", qualifiedByName = "dateToString")
    @Mapping(target = "dataInicio", source = "dataInicio", qualifiedByName = "dateToString")
    @Mapping(target = "dataFim", source = "dataFim", qualifiedByName = "dateToString")
    @Mapping(target = "dataFechado", source = "dataFechado", qualifiedByName = "dateTimeToString")
    @Mapping(target = "diasRestantes", expression = "java(plano.calcularDiasRestantes())")
    @Mapping(target = "prestesATerminar", expression = "java(plano.isPrestesATerminar(5))")
    PlanoResponseDTO toResponse(Plano plano);

    @Named("uuidToString")
    default String uuidToString(UUID id) {
        return id != null ? id.toString() : null;
    }

    @Named("enumToString")
    default String enumToString(Enum<?> enumeration) {
        return enumeration != null ? enumeration.name() : null;
    }

    @Named("dateToString")
    default String dateToString(LocalDate date) {
        return date != null ? date.toString() : null;
    }

    @Named("dateTimeToString")
    default String dateTimeToString(LocalDateTime dateTime) {
        return dateTime != null ? dateTime.toString() : null;
    }
}