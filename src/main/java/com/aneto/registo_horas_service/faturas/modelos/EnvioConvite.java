package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;


@Entity
@Table(schema = "registos", name = "faturas_envio_convite")
@Getter
@Setter
public class EnvioConvite {
    @Id private UUID id;
    private UUID empresaId;
    private UUID envioId;
    private UUID destinatarioId;
    private String email;
    private String nome;
    private String tokenHash;
    private Instant expiraEm;
    private Instant revogadoEm;
    private Instant primeiroAcesso;
    private Instant ultimoDownload;
    private UUID entregaId;
    private UUID desafioId;
    private String desafioHash;
    private Instant desafioExpira;
    private int tentativasCodigo;
    private Instant janelaDesafios;
    private int desafiosNaJanela;
    private String sessaoHash;
    private Instant sessaoExpira;

}
