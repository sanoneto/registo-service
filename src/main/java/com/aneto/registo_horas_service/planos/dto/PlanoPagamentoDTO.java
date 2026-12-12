package com.aneto.registo_horas_service.planos.dto;


import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class PlanoPagamentoDTO {
    private Long id;
    private String nomeSocio;
    private String noSocio;
    private String packName;
    private LocalDate dataPack;
    private int aulasPack;
    private double valor;
    private String assinatura;
    private String emailSocio;
    private String tipoPack; // Adicionado conforme discutimos
    private List<TreinoDTO> registosTreino; // Mapear também os treinos
    private SaldoAulas saldoAulas;

    public record SaldoAulas(Integer adquiridas, long utilizadas, Long disponiveis, EstadoPack estado) {}

    public enum EstadoPack { ATIVO, ESGOTADO, ILIMITADO, INDETERMINADO }
}
