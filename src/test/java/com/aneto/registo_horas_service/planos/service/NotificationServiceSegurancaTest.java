package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PushSubscriptionDTO;
import com.sun.net.httpserver.HttpServer;
import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class NotificationServiceSegurancaTest {
    @Test
    void enviaPushCifradoComChavesSinteticasParaServidorLocal() throws Exception {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        var pares = KeyPairGenerator.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME);
        pares.initialize(new ECGenParameterSpec("secp256r1"));
        var vapid = pares.generateKeyPair();
        var destinatario = pares.generateKeyPair();
        var base64 = Base64.getUrlEncoder().withoutPadding();
        var escalar = ((ECPrivateKey) vapid.getPrivate()).getD().toByteArray();
        byte[] chaveVapid = new byte[32];
        int comprimento = Math.min(escalar.length, chaveVapid.length);
        System.arraycopy(escalar, escalar.length - comprimento, chaveVapid, chaveVapid.length - comprimento, comprimento);
        var servico = new NotificationService();
        ReflectionTestUtils.setField(servico, "publicKey",
                base64.encodeToString(((ECPublicKey) vapid.getPublic()).getQ().getEncoded(false)));
        ReflectionTestUtils.setField(servico, "privateKey", base64.encodeToString(chaveVapid));
        ReflectionTestUtils.setField(servico, "subject", "mailto:notificacoes@example.invalid");

        var corpo = new AtomicReference<byte[]>();
        var autenticacao = new AtomicReference<String>();
        var codificacao = new AtomicReference<String>();
        var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/push-sintetico", troca -> {
            try (troca) {
                autenticacao.set(troca.getRequestHeaders().getFirst("Authorization"));
                codificacao.set(troca.getRequestHeaders().getFirst("Content-Encoding"));
                corpo.set(troca.getRequestBody().readAllBytes());
                troca.sendResponseHeaders(201, -1);
            }
        });
        http.start();
        try {
            var chavePublica = base64.encodeToString(((ECPublicKey) destinatario.getPublic()).getQ().getEncoded(false));
            var subscricao = new PushSubscriptionDTO("http://127.0.0.1:" + http.getAddress().getPort() + "/push-sintetico",
                    null, new PushSubscriptionDTO.Keys(chavePublica, base64.encodeToString(new byte[16])));
            String mensagem = "{\"title\":\"Notificação sintética\"}";
            servico.sendPushNotification(subscricao, mensagem);
            assertNotNull(autenticacao.get());
            assertNotNull(codificacao.get());
            assertNotNull(corpo.get());
            assertTrue(corpo.get().length > mensagem.getBytes(StandardCharsets.UTF_8).length);
            assertFalse(new String(corpo.get(), StandardCharsets.UTF_8).contains(mensagem));
        } finally {
            Arrays.fill(chaveVapid, (byte) 0);
            http.stop(0);
        }
    }
}
