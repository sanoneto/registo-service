package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.Arrays;
import static com.aneto.registo_horas_service.security.CoachGeminiPilot.*;

/** No Spring configuration or runtime switch can authorize spend. */
final class CoachPilotHttps {
    private static final Path SECRET=Path.of("/run/secrets/coach_pilot_gemini");
    private CoachPilotHttps() {}

    static HttpRequest signedRequest(byte[] secret,java.util.concurrent.Callable<byte[]> payload) throws IOException {
        try {
            if(secret.length>257) throw new IOException("Invalid secret");
            String key=new String(secret,StandardCharsets.US_ASCII).strip();
            if(!key.matches("(?:[A-Za-z0-9_-]{20,256}|AQ[.][A-Za-z0-9_-]{20,253})"))
                throw new IOException("Invalid secret");
            return HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(4))
                .header("Content-Type","application/json")
                .header("x-goog-api-key",key)
                .POST(singleUse(payload.call())).build();
        } catch(Exception failure){
            throw new IOException("Invalid request");
        } finally {Arrays.fill(secret,(byte)0);}
    }

    // Refuse a second subscription even if the JDK is configured to retry POST.
    private static HttpRequest.BodyPublisher singleUse(byte[] payload) {
        var first=new java.util.concurrent.atomic.AtomicBoolean(true);
        var body=HttpRequest.BodyPublishers.ofByteArray(payload);
        return HttpRequest.BodyPublishers.fromPublisher(subscriber -> {
            if(first.compareAndSet(true,false)) body.subscribe(subscriber);
            else {
                var subscription=new java.util.concurrent.Flow.Subscription() {
                    public void request(long n) {}
                    public void cancel() {}
                };
                subscriber.onSubscribe(subscription);
                subscriber.onError(new IOException("Replay blocked"));
            }
        },payload.length);
    }

    static HttpClient.Builder clientBuilder() {
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2))
            .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER);
    }

}

