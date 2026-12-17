package com.aneto.registo_horas_service.faturas.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("faturas.limites")
public record FaturaLimites(
        @DefaultValue("9437184") @Min(1024) @Max(20971520) int bytesFicheiro,
        @DefaultValue("9961472") @Min(1024) @Max(41943040) int bytesImportacao,
        @DefaultValue("8") @Min(1) @Max(12) int ficheiros,
        @DefaultValue("12") @Min(1) @Max(25) int paginas,
        @DefaultValue("30000000") @Min(100000) @Max(40000000) int pixelsEntrada,
        @DefaultValue("2400") @Min(480) @Max(3200) int ladoProcessado,
        @DefaultValue("3") @Min(1) @Max(12) int paginasOcr,
        @DefaultValue("1") @Min(1) @Max(2) int concorrenciaOcr,
        @DefaultValue("2") @Min(1) @Max(4) int concorrenciaDocumentos,
        @DefaultValue("15") @Min(1) @Max(40) int segundosProcessamento,
        @DefaultValue("4") @Min(1) @Max(15) int segundosOcrPagina,
        @DefaultValue("512") @Min(128) @Max(1024) int memoriaOcrMiB,
        @DefaultValue("tesseract") String executavelOcr,
        @DefaultValue("por") String idiomaOcr) {
}
