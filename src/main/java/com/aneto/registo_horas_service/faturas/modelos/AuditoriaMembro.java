package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_membro_auditoria")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditoriaMembro {
    @Id
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "autor_user_public_id", nullable = false)
    private UUID autor;

    @Column(name = "membro_user_public_id", nullable = false)
    private UUID membro;

    @Enumerated(EnumType.STRING)
    @Column(name = "papel_anterior", length = 20)
    private PapelEmpresa papelAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "papel_atual", length = 20)
    private PapelEmpresa papelAtual;

    @Column(nullable = false)
    private Instant ocorridoEm;

    public AuditoriaMembro(UUID empresaId, UUID autor, UUID membro, PapelEmpresa anterior, PapelEmpresa atual) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.autor = autor;
        this.membro = membro;
        this.papelAnterior = anterior;
        this.papelAtual = atual;
        this.ocorridoEm = Instant.now();
    }
}
