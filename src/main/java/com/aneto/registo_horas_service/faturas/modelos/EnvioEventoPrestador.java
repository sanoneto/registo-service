package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;


@Entity
@Table(schema = "registos", name = "faturas_envio_evento")
@Getter
@Setter
public class EnvioEventoPrestador {
    @Id private String id;
    private String prestadorId;
    private String tipo;
    private Instant momento;
    private Instant chegada;

}
