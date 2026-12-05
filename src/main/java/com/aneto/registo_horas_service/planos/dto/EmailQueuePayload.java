package com.aneto.registo_horas_service.planos.dto;

public record EmailQueuePayload(
        String name,
        String from,
        String to,
        String subject,
        String message,
        String resetLink,
        String audience
) {}