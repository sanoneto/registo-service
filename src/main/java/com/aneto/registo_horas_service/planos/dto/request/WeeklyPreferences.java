package com.aneto.registo_horas_service.planos.dto.request;

import java.util.List;

/** A posição corresponde à sessão de força, não ao dia de calendário. */
public record WeeklyPreferences(List<List<String>> days, String notes) {}
