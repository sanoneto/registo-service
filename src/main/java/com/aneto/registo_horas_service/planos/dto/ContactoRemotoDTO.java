package com.aneto.registo_horas_service.planos.dto;

public record ContactoRemotoDTO(
        String username,
        String email,
        String telegramChatId,
        String role
) {}