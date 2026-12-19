package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;


@Entity
@Table(schema = "registos", name = "faturas_envio_destinatario")
@Getter
@Setter
public class EnvioDestinatario {
    @Id private UUID id;
    private UUID empresaId;
    private String nome;
    private String email;
    private boolean principal;
    private boolean ativo;
    private Instant verificadoEm;
    private UUID verificacaoId;

}
