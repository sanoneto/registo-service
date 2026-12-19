package com.aneto.registo_horas_service.planos.dto;

public record ExerciseCatalogItemDTO(
        String name,
        String category,
        String subcategory,
        String videoUrl,
        String clinicalIndications,
        Long id,
        com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State videoState,
        String equipment
) {
    public ExerciseCatalogItemDTO(String name, String category, String subcategory, String videoUrl,
                                  String clinicalIndications, Long id,
                                  com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State videoState) {
        this(name,category,subcategory,videoUrl,clinicalIndications,id,videoState,null);
    }

    public ExerciseCatalogItemDTO(String name, String category, String subcategory,
                                  String videoUrl, String clinicalIndications, Long id) {
        this(name, category, subcategory, videoUrl, clinicalIndications, id,
                com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview.State.PENDING);
    }
}
