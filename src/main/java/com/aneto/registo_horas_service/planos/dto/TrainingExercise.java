package com.aneto.registo_horas_service.planos.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TrainingExercise {
    private Integer order;
    private Long exerciseId;
    private String name;
    private String muscleGroup;
    private String equipment;
    private String intensity;
    private String sets;
    private String reps;
    private String rpe;
    private String rest;
    private String tempo;
    private String details;
    private String notas;
    private String cargaSugerida;
    private String cargaAtual;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String cargaAnterior;
    private String videoUrl;
    private String date;
    private String movementPlane;
    private boolean custom; // default false

    // Removido o método 'public Object videoUrl(String linkByExerciseName)'
    // que existia no record, pois ele causava confusão na serialização do Jackson.
    // O valor deve ser atribuído via setter ou builder no serviço.
}
