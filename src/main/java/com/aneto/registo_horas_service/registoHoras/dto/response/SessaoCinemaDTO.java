package com.aneto.registo_horas_service.registoHoras.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessaoCinemaDTO {
    private String cinema;
    private String cidade;
    private String sala;
    private List<String> horarios;
}