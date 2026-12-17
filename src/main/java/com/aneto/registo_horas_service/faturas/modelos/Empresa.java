package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_empresa")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class Empresa {
    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String denominacao;

    @Column(nullable = false, length = 9)
    private String nif;

    public Empresa(String denominacao, String nif) {
        this.id = UUID.randomUUID();
        this.denominacao = denominacao;
        this.nif = nif;
    }
}
