package com.aneto.registo_horas_service.dto.response;

public record ExerciseCatalogItemDTO(
        String name,
        String category,
        String subcategory,
        String videoUrl,
        String clinicalIndications
) {
}