package com.aneto.registo_horas_service.planos.mapper;

import com.aneto.registo_horas_service.planos.dto.TreinoDTO;
import com.aneto.registo_horas_service.planos.modelos.Treino;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TreinoMapper {

    // Converte DTO (entrada) para Entidade (banco)
    @Mapping(target = "id", ignore = true)
    // --- CORREÇÃO AQUI ---
    // RegistoTreino não tem o campo 'registosTreino'.
    // Devemos ignorar o 'planoPagamento' se não estiver a passá-lo manualmente.
    @Mapping(target = "planoPagamento", ignore = true)
    Treino ToTreino(TreinoDTO treinoDTO);

    // Converte a Entidade (banco) para o DTO (saída)
    @Mapping(target = "packValor", source = "packValor")
    TreinoDTO toTreinoDTO(Treino registoTreino);
}