package com.aneto.registo_horas_service.planos.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainingDay {
    private String day;
    private String focus;
    private List<String> primaryMuscles;
    public TrainingDay(String day,List<TrainingExercise> exercises){
        this.day=day;
        this.exercises=exercises;
    }

    @Builder.Default
    private List<TrainingExercise> exercises = new ArrayList<>();
}