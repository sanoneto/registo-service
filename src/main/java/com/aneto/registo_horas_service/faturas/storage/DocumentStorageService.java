package com.aneto.registo_horas_service.faturas.storage;

import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

public interface DocumentStorageService {
    void guardar(String chave, String tipo, byte[] original);
    Optional<byte[]> ler(String chave, int maxBytes);
    URI assinarDownload(String chave);

    default void eliminarRascunho(String chave) {
        throw new StorageException("A eliminação de originais temporários está indisponível.");
    }

    default InputStream abrirOriginal(String chave, int tamanhoEsperado) {
        return ler(chave, tamanhoEsperado).map(ByteArrayInputStream::new)
                .orElseThrow(() -> new StorageException("Original em falta no arquivo."));
    }

    default void guardarRelatorio(String chave, String tipo, Path ficheiro) {
        throw new StorageException("O arquivo de relatórios está indisponível.");
    }

    default URI assinarOriginal(String chave, Duration maximo) {
        return assinarDownload(chave);
    }

    default URI assinarRelatorio(String chave, String nome, Duration maximo) {
        throw new StorageException("O arquivo de relatórios está indisponível.");
    }

    class StorageException extends RuntimeException {
        public StorageException(String mensagem) { super(mensagem); }
    }
}
