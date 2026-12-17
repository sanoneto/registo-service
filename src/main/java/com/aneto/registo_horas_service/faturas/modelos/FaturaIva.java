package com.aneto.registo_horas_service.faturas.modelos;

import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal.ParcelaIva;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Getter
@Table(schema = "registos", name = "faturas_iva")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FaturaIva {
    @Id private UUID id;
    private UUID empresaId;
    private UUID faturaId;
    private String regiao;
    private String regime;
    private BigDecimal taxa;
    private BigDecimal base;
    private BigDecimal imposto;

    public FaturaIva(UUID empresaId, UUID faturaId, ParcelaIva parcela) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.faturaId = faturaId;
        this.regiao = parcela.regiao();
        this.regime = parcela.regime();
        this.taxa = parcela.taxa();
        this.base = parcela.base();
        this.imposto = parcela.imposto();
    }
}
