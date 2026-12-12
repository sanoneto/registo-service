package com.aneto.registo_horas_service.planos.dto;

public record ExerciseCatalogItemDTO(
        String name,
        String category,
        String subcategory,
        String videoUrl,
        String clinicalIndications,
        Long id,
        com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State videoState
) {
    public ExerciseCatalogItemDTO(String name, String category, String subcategory,
                                  String videoUrl, String clinicalIndications, Long id) {
        this(name, category, subcategory, videoUrl, clinicalIndications, id,
                com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State.PENDING);
    }
}
