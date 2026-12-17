package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;


@Entity
@Table(schema = "registos", name = "faturas_envio_item")
@Getter
@Setter
public class EnvioFaturaItem {
    @Id private UUID id;
    private UUID empresaId;
    private UUID envioId;
    private UUID faturaId;
    private String revisao;
    private boolean aposFecho;

}
