package com.aneto.registo_horas_service.planos.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MacroDistribution {
    private String protein;
    private String carbs;
    private String fats;
}