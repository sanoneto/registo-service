package com.aneto.registo_horas_service.faturas.storage;

import com.aneto.registo_horas_service.faturas.config.FaturaR2Properties;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

public final class CloudflareR2StorageService implements DocumentStorageService, AutoCloseable {
    private static final String INDISPONIVEL = "O arquivo documental está temporariamente indisponível.";
    private final S3Client cliente;
    private final S3Presigner assinador;
    private final String bucket;
    private final Duration duracao;

    public CloudflareR2StorageService(FaturaR2Properties config) {
        if (config.accountId() == null || !config.accountId().matches("[a-f0-9]{32}")
                || config.bucket() == null || !config.bucket().matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]")
                || config.urlSegundos() < 15 || config.urlSegundos() > 300
                || config.accessKey() == null || config.accessKey().isBlank()
                || config.secretKey() == null || config.secretKey().isBlank()) {
            throw new IllegalArgumentException("Configuração do arquivo R2 incompleta ou inválida.");
        }

        this.bucket = config.bucket();
        this.duracao = Duration.ofSeconds(config.urlSegundos());
        URI endpoint = URI.create("https://" + config.accountId() + ".eu.r2.cloudflarestorage.com");
        var credenciais = StaticCredentialsProvider.create(AwsBasicCredentials.create(config.accessKey(), config.secretKey()));
        var s3 = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        var regiao = Region.of("auto");
        this.cliente = S3Client.builder().endpointOverride(endpoint).region(regiao)
                .serviceConfiguration(s3).credentialsProvider(credenciais)
                .overrideConfiguration(b -> b.apiCallTimeout(Duration.ofSeconds(8))
                        .apiCallAttemptTimeout(Duration.ofSeconds(4))).build();
        this.assinador = S3Presigner.builder().endpointOverride(endpoint).region(regiao)
                .serviceConfiguration(s3).credentialsProvider(credenciais).build();
    }

    @Override
    public void guardar(String chave, String tipo, byte[] original) {
        try {
            var pedido = PutObjectRequest.builder().bucket(bucket).key(chave).contentType(tipo)
                    .overrideConfiguration(b -> b.putHeader("If-None-Match", List.of("*"))).build();
            cliente.putObject(pedido, RequestBody.fromBytes(original));
        } catch (S3Exception erro) {
            // Uma repetição pode encontrar o objeto já gravado. O chamador verifica os bytes.
            if (erro.statusCode() != 412) throw new StorageException(INDISPONIVEL);
        } catch (SdkException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public void eliminarRascunho(String chave) {
        if (chave == null || !chave.matches("[0-9a-f-]{36}/[0-9a-f-]{36}")) {
            throw new StorageException("Identificador de original inválido.");
        }
        try {
            cliente.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(chave).build());
        } catch (S3Exception erro) {
            if (erro.statusCode() != 404) throw new StorageException(INDISPONIVEL);
        } catch (SdkException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public Optional<byte[]> ler(String chave, int maxBytes) {
        try (var stream = cliente.getObject(GetObjectRequest.builder().bucket(bucket).key(chave).build())) {
            if (stream.response().contentLength() > maxBytes) {
                stream.abort();
                throw new StorageException("Tamanho do original incompatível.");
            }
            byte[] bytes = stream.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) throw new StorageException("Tamanho do original incompatível.");
            return Optional.of(bytes);
        } catch (S3Exception erro) {
            if (erro.statusCode() == 404) return Optional.empty();
            throw new StorageException(INDISPONIVEL);
        } catch (SdkException | IOException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public InputStream abrirOriginal(String chave, int tamanhoEsperado) {
        try {
            var original = cliente.getObject(GetObjectRequest.builder().bucket(bucket).key(chave).build());
            if (original.response().contentLength() != tamanhoEsperado) {
                original.abort();
                throw new StorageException("Tamanho do original incompatível.");
            }
            return original;
        } catch (SdkException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public void guardarRelatorio(String chave, String tipo, Path ficheiro) {
        exigirCaminhoRelatorio(chave);
        try {
            var pedido = PutObjectRequest.builder().bucket(bucket).key(chave).contentType(tipo).cacheControl("private, no-store")
                    .overrideConfiguration(b -> b.putHeader("If-None-Match", List.of("*"))
                            .apiCallTimeout(Duration.ofMinutes(3)).apiCallAttemptTimeout(Duration.ofSeconds(85))).build();
            cliente.putObject(pedido, RequestBody.fromFile(ficheiro));
        } catch (SdkException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public URI assinarDownload(String chave) {
        return assinar(chave, "attachment", duracao);
    }

    @Override
    public URI assinarOriginal(String chave, Duration maximo) {
        Duration prazo = duracao.compareTo(maximo) <= 0 ? duracao : maximo;
        return assinar(chave, "attachment", prazo);
    }

    @Override
    public URI assinarRelatorio(String chave, String nome, Duration maximo) {
        exigirCaminhoRelatorio(chave);
        if (!nome.matches("[a-z0-9-]+\\.(xlsx|csv|pdf|zip)") || maximo.isZero() || maximo.isNegative()) {
            throw new StorageException("Nome ou prazo de relatório inválido.");
        }
        Duration prazo = duracao.compareTo(maximo) <= 0 ? duracao : maximo;
        return assinar(chave, "attachment; filename=\"" + nome + "\"", prazo);
    }

    private static void exigirCaminhoRelatorio(String chave) {
        if (chave == null || !chave.matches("relatorios/(?:[0-9a-f-]{36}/){2}[0-9a-f-]{36}\\.(xlsx|csv|pdf|zip)")) {
            throw new StorageException("Localização de relatório inválida.");
        }
    }

    private URI assinar(String chave, String disposition, Duration validade) {
        try {
            var pedido = GetObjectRequest.builder().bucket(bucket).key(chave)
                    .responseContentDisposition(disposition).responseCacheControl("private, no-store").build();
            return URI.create(assinador.presignGetObject(b -> b.signatureDuration(validade)
                    .getObjectRequest(pedido)).url().toExternalForm());
        } catch (SdkException erro) {
            throw new StorageException(INDISPONIVEL);
        }
    }

    @Override
    public void close() {
        assinador.close();
        cliente.close();
    }
}
