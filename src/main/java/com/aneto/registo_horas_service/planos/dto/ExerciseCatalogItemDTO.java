package com.aneto.registo_horas_service.planos.dto;

public record ExerciseCatalogItemDTO(
        String name,
        String category,
        String subcategory,
        String videoUrl,
        String clinicalIndications,
        Long id
) {
}
