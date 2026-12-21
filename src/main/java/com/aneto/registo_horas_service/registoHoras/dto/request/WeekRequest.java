package com.aneto.registo_horas_service.registoHoras.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record WeekRequest(@NotNull @Size(min = 1, max = 7) List<@NotNull @Valid RegisterRequest> entries) {}
