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

    static HttpRequest request(Fixture fixture,byte[] secret) throws IOException {
        return signedRequest(secret,()->encode(fixture));
    }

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

    interface MockExchange { byte[] reply(HttpRequest request) throws IOException; }

    static byte[] simulate(CoachPilotRun.Permit permit,MockExchange mock) throws IOException {
        var req=request(permit.fixture(),"synthetic_dev_key_not_valid".getBytes(StandardCharsets.US_ASCII));
        permit.consume();
        return mock.reply(req);
    }

    // A caller without a persistent reservation must never reach the network.
    static byte[] send(Fixture fixture) throws IOException {
        throw new IOException("Real transport disabled");
    }

    static HttpClient.Builder clientBuilder() {
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2))
            .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER);
    }

    static byte[] dispatch(CoachPilotRun.Permit permit) throws IOException {
        if(AUTHORIZED_MICRO_EUR<HOLD) throw new IOException("Real transport disabled");
        if(!Files.isRegularFile(SECRET,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Secret unavailable");
        try(var file=Files.newInputStream(SECRET,LinkOption.NOFOLLOW_LINKS);
            var client=clientBuilder().build()) {
            var req=request(permit.fixture(),file.readNBytes(258));
            permit.consume();
            return exchange(client,req);
        } catch(IOException | RuntimeException e) {
            throw new IOException("Transport unavailable");
        }
    }

    // Test seam: a caller without a permit may only reach a loopback TLS fixture.
    static byte[] localExchange(HttpClient client,HttpRequest req) throws IOException {
        if(!"https".equals(req.uri().getScheme()) || !"127.0.0.1".equals(req.uri().getHost())
                || client.followRedirects()!=HttpClient.Redirect.NEVER)
            throw new IOException("Local TLS required");
        return exchange(client,req);
    }

    private static byte[] exchange(HttpClient client,HttpRequest req) throws IOException {
        try {
            var response=client.send(req,HttpResponse.BodyHandlers.ofInputStream());
            try(var stream=response.body()) {
                if(response.statusCode()!=200 || !response.headers().firstValue("Content-Type")
                    .orElse("").split(";")[0].trim().equalsIgnoreCase("application/json"))
                    throw new IOException("Invalid response");
                var bytes=stream.readNBytes(65537);
                if(bytes.length>65536) throw new IOException("Response too large");
                return bytes;
            }
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Transport interrupted");
        } catch(IOException | RuntimeException e) {
            throw new IOException("Transport unavailable");
        }
    }
}
