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

    @Value("${studio.r2.allow-shared-account:false}")
    private boolean allowSharedAccount;

    @Value("${r2.bucket-name}")
    private String generalBucket;

    @Value("${r2.access-key}")
    private String accessKey;

    @Value("${r2.secret-key}")
    private String secretKey;

    @org.springframework.context.annotation.Profile("studio-dev & !studio-prod")
    @Bean(destroyMethod = "close")
    public StudioStore studioStore(
            @Value("${studio.endpoint:http://studio-r2:4566}") URI endpoint,
            @Value("${studio.r2.account-id:}") String account,
            @Value("${studio.r2.access-key:}") String key,
            @Value("${studio.r2.secret-key:}") String secret) {
        boolean fixture = URI.create("http://studio-r2:4566").equals(endpoint);
        if (!fixture && (!account.matches("[0-9a-f]{32}") || (account.equals(accountId) && !allowSharedAccount)
                || key.isBlank() || secret.isBlank() || key.equals(accessKey) || secret.equals(secretKey)
                || !endpoint.equals(URI.create("https://"+account+".r2.cloudflarestorage.com"))))
            throw new IllegalStateException("Destino de revisão DEV inválido");
        var credentials = fixture ? AwsBasicCredentials.create("test","test") : AwsBasicCredentials.create(key,secret);
        var devClient = software.amazon.awssdk.services.s3.S3Client.builder()
                .endpointOverride(endpoint).region(Region.of(fixture?"us-east-1":"auto"))
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .forcePathStyle(true).build();
        var store = new StudioStore(devClient,"studio-dev-private");
        return fixture ? store : verifyScope(store, generalBucket, "studio-prod-private");
    }

    @Bean(destroyMethod = "close")
    @org.springframework.context.annotation.Profile("studio-prod")
    @org.springframework.context.annotation.Lazy(false)
    public StudioStore productionStudioStore(
            org.springframework.core.env.Environment environment,
            org.springframework.boot.autoconfigure.web.servlet.MultipartProperties limits,
            @Value("${studio.r2.account-id}") String account,
            @Value("${studio.r2.bucket}") String bucket,
            @Value("${studio.r2.access-key}") String key,
            @Value("${studio.r2.secret-key}") String secret,
            @Value("${r2.bucket-name}") String sharedBucket) throws java.io.IOException, InterruptedException {
        if (environment.matchesProfiles("studio-dev", "local", "dev", "test")
                || !account.matches("[0-9a-f]{32}") || !"studio-prod-private".equals(bucket)
                || bucket.equals(sharedBucket) || bucket.equals("studio-dev-private")
                || key.isBlank() || secret.isBlank() || key.equals(accessKey) || secret.equals(secretKey)
                || !limits.isEnabled() || limits.getMaxFileSize().toBytes()!=64L*1024*1024 || limits.getMaxRequestSize().toBytes()!=65L*1024*1024)
            throw new IllegalStateException("Configuração privada do Video Studio inválida");
        var probe = new ProcessBuilder("ffprobe","-version").redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!probe.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || probe.exitValue()!=0)
                throw new IllegalStateException("ffprobe indisponível");
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
        var client = software.amazon.awssdk.services.s3.S3Client.builder()
                .endpointOverride(URI.create("https://"+account+".r2.cloudflarestorage.com"))
                .region(Region.of("auto")).forcePathStyle(true)
                .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofSeconds(90)))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key,secret)))
                .build();
        return verifyScope(new StudioStore(client,bucket), sharedBucket, "studio-dev-private");
    }

    static StudioStore verifyScope(StudioStore store, String shared, String opposite) {
        try {
            var client = store.client();
            client.headBucket(head(store.bucket()));
            requireForbidden(() -> client.listBuckets(software.amazon.awssdk.services.s3.model.ListBucketsRequest.builder()
                    .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofSeconds(8))).build()));
            requireForbidden(() -> client.headBucket(head(shared)));
            requireForbidden(() -> client.headBucket(head(opposite)));
            return store;
        } catch (RuntimeException failure) {
            store.close();
            throw new IllegalStateException("Isolamento R2 não confirmado");
        }
    }

    private static software.amazon.awssdk.services.s3.model.HeadBucketRequest head(String bucket) {
        return software.amazon.awssdk.services.s3.model.HeadBucketRequest.builder().bucket(bucket)
                .overrideConfiguration(c -> c.apiCallTimeout(java.time.Duration.ofSeconds(8))).build();
    }

    private static void requireForbidden(Runnable operation) {
        try {
            operation.run();
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 403) return;
            throw e;
        }
        throw new IllegalStateException("Permissões R2 excessivas");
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