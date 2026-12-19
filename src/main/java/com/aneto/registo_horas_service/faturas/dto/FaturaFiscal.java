package com.aneto.registo_horas_service.faturas.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record FaturaFiscal(
        String paisEmitente, String nifEmitente, String nomeEmitente, String nifAdquirente,
        String tipo, String numero, String atcud, LocalDate dataEmissao, String moeda,
        @JsonSerialize(using = ToStringSerializer.class) BigDecimal total, @JsonSerialize(using = ToStringSerializer.class) BigDecimal iva, List<ParcelaIva> parcelas) {
    public record ParcelaIva(String regiao, String regime,
                            @JsonSerialize(using = ToStringSerializer.class) BigDecimal taxa,
                            @JsonSerialize(using = ToStringSerializer.class) BigDecimal base,
                            @JsonSerialize(using = ToStringSerializer.class) BigDecimal imposto) {}
}
