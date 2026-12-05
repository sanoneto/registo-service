package com.aneto.registo_horas_service.registoHoras.dto.response;


import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record RegisterResponse(
        UUID publicId,
        String userName,
        String projectName,
        LocalDate dataRegisto,
        LocalTime horaEntrada,
        LocalTime horaSaida,
        double horasTrabalhadas,
         String descricao,
        Boolean hasAuditHistory

) {
}
