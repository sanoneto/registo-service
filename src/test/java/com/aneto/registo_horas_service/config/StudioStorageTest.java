package com.aneto.registo_horas_service.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.unit.DataSize;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;

class StudioStorageTest {
    private final R2Config config = new R2Config();
    private final String account = "a".repeat(32);

    @Test
    void devRefusesUntrustedEndpointAndMissingIdentity() {
        assertThrows(IllegalStateException.class, () -> config.studioStore(
                URI.create("https://example.invalid"),account,"fake","fake"));
        assertThrows(IllegalStateException.class, () -> config.studioStore(
                URI.create("https://"+account+".r2.cloudflarestorage.com"),account,"",""));
    }

    @Test
    void productionRejectsSharedBucketDevelopmentAndUnexpectedLimits() {
        var env = new MockEnvironment();
        env.setActiveProfiles("studio-prod");
        var limits = new MultipartProperties();
        limits.setMaxFileSize(DataSize.ofMegabytes(10));
        limits.setMaxRequestSize(DataSize.ofMegabytes(10));
        for (String bucket : new String[]{"shared","studio-dev-private","invalid/name"}) {
            assertThrows(IllegalStateException.class, () -> config.productionStudioStore(
                    env,limits,account,bucket,"fake","fake","shared"));
        }
        env.addActiveProfile("studio-dev");
        assertThrows(IllegalStateException.class, () -> config.productionStudioStore(
                env,limits,account,"studio-prod-private","fake","fake","shared"));
        env.setActiveProfiles("studio-prod");
        limits.setMaxFileSize(DataSize.ofMegabytes(128));
        assertThrows(IllegalStateException.class, () -> config.productionStudioStore(
                env,limits,account,"studio-prod-private","fake","fake","shared"));
    }
}
