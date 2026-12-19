package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_aprovisionamento_auditoria")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class AuditoriaAprovisionamento {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID utilizadorId;
    private UUID autorId;
    private boolean permitidoAntes;
    private boolean permitido;
    private Instant ocorridoEm;

    public AuditoriaAprovisionamento(UUID utilizadorId, UUID autorId, boolean permitidoAntes, boolean permitido) {
        this.utilizadorId = utilizadorId;
        this.autorId = autorId;
        this.permitidoAntes = permitidoAntes;
        this.permitido = permitido;
        this.ocorridoEm = Instant.now();
    }
}
