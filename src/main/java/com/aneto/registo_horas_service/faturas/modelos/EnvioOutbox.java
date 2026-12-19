package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;


@Entity
@Table(schema = "registos", name = "faturas_envio_outbox")
@Getter
@Setter
public class EnvioOutbox {
    @Id private UUID id;
    private UUID empresaId;
    private UUID destinatarioId;
    private UUID conviteId;
    @Enumerated(EnumType.STRING) private Tipo tipo;
    @Enumerated(EnumType.STRING) private Estado estado;
    private Instant criadoEm;
    private Instant proximaEm;
    private Instant repetirDepois;
    private Instant expiraEm;
    private String provaHash;
    private int publicacoes;
    private int tentativas;
    private UUID reserva;
    private Instant iniciadoEm;
    private String prestadorId;
    private Instant aceiteEm;
    private Instant entregueEm;
    private Instant ultimoEventoEm;
    private String erro;
    public enum Tipo { VERIFICACAO, CONVITE, CODIGO }
    public enum Estado { PENDENTE, A_ENVIAR, ACEITE, ENTREGUE, FALHA, INCERTO, CANCELADO }
}
