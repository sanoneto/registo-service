package com.aneto.registo_horas_service.registoHoras.dto.response;

public record ErrorResponse(
        String message,
        int status
) {
}