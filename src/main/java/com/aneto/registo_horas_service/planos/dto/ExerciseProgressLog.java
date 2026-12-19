package com.aneto.registo_horas_service.planos.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExerciseProgressLog {
    @JsonAlias("name")
    private String exerciseName;
    private String muscleGroup;
    private String weight;
    @JsonAlias("cargaSugerida")
    private String cargaAtual;
    private String date;
}