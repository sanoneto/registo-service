package com.aneto.registo_horas_service.registoHoras.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class BusinessHours {
    private BusinessHours() {}
    public record Company(UUID id, String name, String role) {}
    public record Project(@NotBlank @Size(max=120) String name, @NotBlank @Size(max=120) String client,
                          @Min(1) @Max(1000000) int budget,
                          @NotNull @PositiveOrZero @Digits(integer=8, fraction=2) BigDecimal rate,
                          @NotNull @PositiveOrZero @Digits(integer=8, fraction=2) BigDecimal cost,
                          boolean billable) {}
    public record Entry(@NotNull UUID projectId, @NotNull LocalDate day,
                        @NotNull LocalTime start, @NotNull LocalTime end) {}
    public record ProjectView(UUID id, String projectName, String client, int requiredHours,
                              BigDecimal hourlyRate, BigDecimal cost, boolean billable) {}
    public record EntryView(String projectName, LocalDate dateRegisto, long minutes) {}
    public record Summary(List<ProjectView> projects, List<EntryView> entries, boolean financial, boolean write) {}
}
