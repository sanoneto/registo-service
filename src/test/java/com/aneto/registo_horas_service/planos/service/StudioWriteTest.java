package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.config.R2Config.StudioStore;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudioWriteTest {
    @ParameterizedTest
    @ValueSource(ints={200,412,403,409,500})
    void onlyPreconditionFailureCanResume(int status) {
        var client = mock(S3Client.class);
        var store = new StudioStore(client,"studio-dev-private");
        if (status != 200) when(client.putObject(any(PutObjectRequest.class),any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(status).build());
        Runnable write = () -> VideoStudioService.putIfAbsent(store,"sample",new byte[]{1});
        if (status == 200 || status == 412) write.run();
        else assertThrows(S3Exception.class,write::run);
        var request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(),any(RequestBody.class));
        assertEquals(java.util.List.of("*"),request.getValue().overrideConfiguration().orElseThrow()
                .headers().get("If-None-Match"));
    }
}
