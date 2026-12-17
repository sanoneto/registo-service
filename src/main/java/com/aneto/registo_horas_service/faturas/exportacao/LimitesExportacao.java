package com.aneto.registo_horas_service.faturas.exportacao;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("faturas.exportacoes")
public record LimitesExportacao(@DefaultValue("false") boolean enabled,
        @DefaultValue("2000") @Min(1) @Max(5000) int maxFaturas,
        @DefaultValue("250") @Min(1) @Max(512) int maxMiB,
        @DefaultValue("1") @Min(1) @Max(2) int concorrencia,
        @DefaultValue("3") @Min(1) @Max(10) int filaEmpresa,
        @DefaultValue("24") @Min(1) @Max(168) int validadeHoras,
        @DefaultValue("20") @Min(2) @Max(60) int reservaMinutos) {
    public long maxBytes() { return maxMiB * 1_048_576L; }
}
