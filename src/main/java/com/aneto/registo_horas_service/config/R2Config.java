package com.aneto.registo_horas_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

@Configuration
public class R2Config {

    @Value("${r2.account-id}")
    private String accountId;

    @Value("${r2.access-key}")
    private String accessKey;

    @Value("${r2.secret-key}")
    private String secretKey;

    @org.springframework.context.annotation.Profile("studio-dev")
    @Bean(destroyMethod = "close")
    public StudioStore studioStore(@Value("${studio.endpoint:http://studio-r2:4566}") URI endpoint) {
        boolean fixture=URI.create("http://studio-r2:4566").equals(endpoint);
        if (!fixture && (!accountId.matches("[0-9a-f]{32}") ||
            !endpoint.equals(URI.create("https://"+accountId+".r2.cloudflarestorage.com"))))
            throw new IllegalStateException("Destino de revisão DEV inválido");
        return new StudioStore(software.amazon.awssdk.services.s3.S3Client.builder()
                .endpointOverride(endpoint).region(Region.of(fixture?"us-east-1":"auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey,secretKey)))
                .forcePathStyle(true).build(),"studio-dev-private");
    }

    public record StudioStore(software.amazon.awssdk.services.s3.S3Client client,String bucket) implements AutoCloseable {
        public void close(){client.close();}
    }

    @Bean(name = "r2Presigner")
    public S3Presigner r2Presigner() {
        S3Configuration serviceConfiguration = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .build();

        return S3Presigner.builder()
                .region(Region.of("auto"))
                .endpointOverride(URI.create("https://" + accountId + ".r2.cloudflarestorage.com"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(serviceConfiguration)
                .build();
    }
}