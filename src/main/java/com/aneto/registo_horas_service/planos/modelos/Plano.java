package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Data
@Entity
@Table(name = "planos", schema = "REGISTOS")
@AllArgsConstructor
@NoArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@org.hibernate.annotations.SQLRestriction("retirado_em is null")
public class Plano {
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "retirado_em")
    private java.time.Instant retiradoEm;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String nomeAluno;
    private UUID clienteId;
    @Version
    private long versao;
    private UUID aprovadoPor;
    private java.time.Instant aprovadoEm;

    @Column(columnDefinition = "TEXT")
    private String objetivo;

    private String especialista;

    @Enumerated(EnumType.STRING)
    private EstadoPlano estadoPlano;

    @Enumerated(EnumType.STRING)
    private EstadoPedido estadoPedido;

    private String link;

    @CreationTimestamp
    private LocalDate dataCreate;

    @UpdateTimestamp
    private LocalDate dataUpdate;

    private String recommended;

    @Column(name = "semana_ciclo")
    private int semanaCiclo = 1;

    @Column(name = "deload")
    private boolean deload;

    @Column(name = "conta_associada")
    private boolean contaAssociada = true;

    @Column(name = "aluno_temp_id")
    private String alunoTempId;

    @Column(name = "data_inicio")
    private LocalDate dataInicio;

    @Column(name = "data_fim")
    private LocalDate dataFim;

    @Column(name = "data_fechado")
    private LocalDateTime dataFechado;

    public boolean isFechado() {
        return (estadoPlano != null && "FECHADO".equalsIgnoreCase(estadoPlano.name()))
                || (estadoPedido != null && "FECHADO".equalsIgnoreCase(estadoPedido.name()));
    }

    public Long calcularDiasRestantes() {
        if (dataFim == null) return null;
        return ChronoUnit.DAYS.between(LocalDate.now(), dataFim);
    }

    public boolean isPrestesATerminar(int diasAviso) {
        Long dias = calcularDiasRestantes();
        return dias != null && dias >= 0 && dias <= diasAviso && !isFechado();
    }
}