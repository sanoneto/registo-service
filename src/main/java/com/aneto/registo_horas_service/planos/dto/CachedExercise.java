package com.aneto.registo_horas_service.planos.dto;

import java.io.Serializable;

public record CachedExercise(
        String name,
        String category,
        String subcategory,
        String videoUrl,
        String clinicalIndications
) implements Serializable {
}