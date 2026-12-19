package com.aneto.registo_horas_service.faturas.envios;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("faturas.envios")
public record EnviosProperties(@DefaultValue("false") boolean workerEnabled, String urlPortal,
                               String chaveTokens, String chaveInterna) {
    @Override public String toString() { return "EnviosProperties"; }
}
