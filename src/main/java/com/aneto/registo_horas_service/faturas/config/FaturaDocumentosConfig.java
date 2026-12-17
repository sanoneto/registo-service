package com.aneto.registo_horas_service.faturas.config;

import com.aneto.registo_horas_service.faturas.storage.CloudflareR2StorageService;
import com.aneto.registo_horas_service.faturas.exportacao.LimitesExportacao;
import com.aneto.registo_horas_service.faturas.envios.EnviosProperties;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({FaturaLimites.class, FaturaR2Properties.class, LimitesExportacao.class, EnviosProperties.class})
public class FaturaDocumentosConfig {
    @Bean
    @ConditionalOnProperty(prefix = "faturas.r2", name = "enabled", havingValue = "true")
    CloudflareR2StorageService armazenamentoR2(FaturaR2Properties properties) {
        return new CloudflareR2StorageService(properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "faturas.r2", name = "enabled", havingValue = "false", matchIfMissing = true)
    DocumentStorageService armazenamentoInativo() {
        return new DocumentStorageService() {
            @Override
            public void guardar(String chave, String tipo, byte[] original) { throw indisponivel(); }
            @Override
            public java.util.Optional<byte[]> ler(String chave, int maxBytes) { throw indisponivel(); }
            @Override
            public java.net.URI assinarDownload(String chave) { throw indisponivel(); }

            private StorageException indisponivel() {
                return new StorageException("O arquivo documental ainda não está configurado.");
            }
        };
    }
}
