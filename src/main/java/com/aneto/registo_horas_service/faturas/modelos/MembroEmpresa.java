package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_membro")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class MembroEmpresa {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "empresa_id", nullable = false, updatable = false)
    private Empresa empresa;

    @Column(name = "user_public_id", nullable = false, updatable = false)
    private UUID userPublicId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PapelEmpresa papel;

    @Column(nullable = false)
    private boolean ativo;

    public MembroEmpresa(Empresa empresa, UUID userPublicId, PapelEmpresa papel) {
        this.id = UUID.randomUUID();
        this.empresa = empresa;
        this.userPublicId = userPublicId;
        atribuirPapel(papel);
    }

    public void atribuirPapel(PapelEmpresa papel) {
        this.papel = papel;
        this.ativo = true;
    }

    public void revogar() {
        this.ativo = false;
    }
}
