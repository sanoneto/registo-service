package com.aneto.registo_horas_service.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudioScopeTest {
    @ParameterizedTest
    @ValueSource(strings={"ok","own","inventory","shared","other","missing","timeout"})
    void requiresPositiveAndNegativeEvidence(String scenario) {
        var client = mock(S3Client.class);
        var store = new R2Config.StudioStore(client,"own");
        when(client.headBucket(any(HeadBucketRequest.class))).thenAnswer(call -> {
            String name = call.<HeadBucketRequest>getArgument(0).bucket();
            if ("own".equals(name) != name.equals(scenario)) return HeadBucketResponse.builder().build();
            if ("timeout".equals(scenario)) throw new IllegalStateException();
            throw S3Exception.builder().statusCode("missing".equals(scenario) ? 404 : 403).build();
        });
        when(client.listBuckets(any(ListBucketsRequest.class))).thenAnswer(call -> {
            if ("inventory".equals(scenario)) return ListBucketsResponse.builder().build();
            throw S3Exception.builder().statusCode(403).build();
        });
        if ("ok".equals(scenario)) {
            assertSame(store,R2Config.verifyScope(store,"shared","other"));
            verify(client,never()).close();
        } else {
            assertThrows(IllegalStateException.class, () -> R2Config.verifyScope(store,"shared","other"));
            verify(client).close();
        }
    }
}
