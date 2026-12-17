package com.aneto.registo_horas_service.faturas.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("faturas.r2")
public record FaturaR2Properties(
        String accountId, String bucket, String accessKey, String secretKey,
        @DefaultValue("120") int urlSegundos) {
    @Override
    public String toString() { return "FaturaR2Properties"; }
}
