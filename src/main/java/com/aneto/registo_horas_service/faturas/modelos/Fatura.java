package com.aneto.registo_horas_service.faturas.modelos;

import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_fatura")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Fatura {
    @Id private UUID id;
    private UUID empresaId;
    private UUID importacaoId;
    private UUID autor;
    private Instant confirmadaEm;
    private String paisEmitente;
    private String nifEmitente;
    private String nomeEmitente;
    private String nifAdquirente;
    private String tipo;
    private String numero;
    private String numeroNormalizado;
    private String atcud;
    private LocalDate dataEmissao;
    private String moeda;
    private BigDecimal total;
    private BigDecimal iva;
    private String confirmacaoSha256;
    private String categoria;

    public void classificar(String categoria) {
        this.categoria = categoria;
    }

    public Fatura(UUID empresaId, UUID importacaoId, UUID autor, FaturaFiscal dados, String numeroNormalizado, String confirmacaoSha256) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.importacaoId = importacaoId;
        this.autor = autor;
        this.confirmadaEm = Instant.now();
        this.paisEmitente = dados.paisEmitente();
        this.nifEmitente = dados.nifEmitente();
        this.nomeEmitente = dados.nomeEmitente();
        this.nifAdquirente = dados.nifAdquirente();
        this.tipo = dados.tipo();
        this.numero = dados.numero();
        this.numeroNormalizado = numeroNormalizado;
        this.atcud = dados.atcud();
        this.dataEmissao = dados.dataEmissao();
        this.moeda = dados.moeda();
        this.total = dados.total();
        this.iva = dados.iva();
        this.confirmacaoSha256 = confirmacaoSha256;
    }
}
