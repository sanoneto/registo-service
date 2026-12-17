package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
public class ProvasContabilista {
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private final EnviosProperties config;
    private final SecureRandom aleatorio = new SecureRandom();

    public ProvasContabilista(EnviosProperties config) { this.config = config; }

    public String token(String tipo, UUID id) {
        return id + "." + B64.encodeToString(mac("token/" + tipo + "/" + id));
    }

    public String codigo(UUID id) {
        long n = Integer.toUnsignedLong(ByteBuffer.wrap(mac("codigo/" + id)).getInt());
        return String.format(Locale.ROOT, "%08d", n % 100_000_000);
    }

    public String novaSessao(UUID id) {
        byte[] dados = new byte[32];
        aleatorio.nextBytes(dados);
        return id + "." + B64.encodeToString(dados);
    }

    public UUID seletor(String token) {
        if (token == null || !token.matches("[0-9a-f-]{36}\\.[A-Za-z0-9_-]{43}")) throw recusado();
        try { return UUID.fromString(token.substring(0, 36)); }
        catch (IllegalArgumentException erro) { throw recusado(); }
    }

    public String hash(String valor) { return HexFormat.of().formatHex(mac("prova/" + valor)); }

    public boolean confere(String guardado, String valor) {
        return guardado != null && valor != null && iguais(guardado, hash(valor));
    }

    public void exigirInterno(String chave) {
        if (config.chaveInterna() == null || config.chaveInterna().length() < 32 || chave == null || chave.length() > 512
                || !iguais(config.chaveInterna(), chave)) throw recusado();
    }

    public String link(String operacao, String token) {
        if (config.urlPortal() == null) throw indisponivel();
        try {
            URI base = URI.create(config.urlPortal());
            boolean https = "https".equals(base.getScheme());
            boolean local = "http".equals(base.getScheme()) && Set.of("localhost", "127.0.0.1").contains(Objects.toString(base.getHost(), ""));
            if ((!https && !local) || base.getHost() == null || base.getUserInfo() != null
                    || base.getRawFragment() != null || base.getRawQuery() != null) throw indisponivel();
            return base.resolve("/contabilista").toASCIIString() + "#" + operacao + "=" + token;
        } catch (IllegalArgumentException erro) { throw indisponivel(); }
    }

    private byte[] mac(String texto) {
        if (config.chaveTokens() == null || config.chaveTokens().length() < 32) throw indisponivel();
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(config.chaveTokens().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hmac.doFinal(texto.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException erro) { throw new IllegalStateException("HMAC indisponível.", erro); }
    }

    private static boolean iguais(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    static FaturaPedidoException recusado() {
        return new FaturaPedidoException(HttpStatus.UNAUTHORIZED, "ACESSO_CONTABILISTA_INVALIDO", "Acesso inválido ou expirado.");
    }

    static FaturaPedidoException indisponivel() {
        return new FaturaPedidoException(HttpStatus.SERVICE_UNAVAILABLE, "ENVIO_SEM_CONFIGURACAO", "O serviço de convites ainda não está configurado.");
    }
}
