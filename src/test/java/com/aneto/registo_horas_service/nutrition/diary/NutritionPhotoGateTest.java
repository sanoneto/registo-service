package com.aneto.registo_horas_service.nutrition.diary;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.io.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NutritionPhotoGateTest {
    private final Instant now=Instant.now();
    private final NutritionPhotoGate.Tariff rate=new NutritionPhotoGate.Tariff(BigDecimal.ONE,BigDecimal.ONE,now.plusSeconds(600));

    @Test void costBoundAndExpiredPrice() {
        NutritionPhotoGate.checkCost(rate,4488,now);
        assertThrows(ResponseStatusException.class,()->NutritionPhotoGate.checkCost(rate,4489,now));
        assertThrows(ResponseStatusException.class,()->NutritionPhotoGate.checkCost(rate,1,now.plusSeconds(600)));
    }

    private byte[] jpeg() throws IOException {
        var b=new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(80,80,1),"jpeg",b);
        var bytes=b.toByteArray();
        b.reset();
        b.write(bytes,0,2);
        b.write(new byte[]{-1,-2,0,9});
        b.write("PRIVATE".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        b.write(bytes,2,bytes.length-2);
        return b.toByteArray();
    }

    @Test void onlySanitizedJpeg() throws IOException {
        byte[] image=NutritionPhotoGate.sanitize(new ByteArrayInputStream(jpeg()));
        assertFalse(new String(image,java.nio.charset.StandardCharsets.ISO_8859_1).contains("PRIVATE"));
        assertThrows(IllegalArgumentException.class,()->NutritionPhotoGate.sanitize(new ByteArrayInputStream(new byte[64])));
        assertThrows(IllegalArgumentException.class,()->NutritionPhotoGate.sanitize(new ByteArrayInputStream(new byte[4194305])));
    }

    @Test void oldConsentAndDeniedChargeNeverReachModel() throws IOException {
        var bridge=mock(NutritionBillingBridge.class);
        var model=mock(NutritionPhotoGate.Provider.class);
        var gate=new NutritionPhotoGate(bridge,model,rate,"photo-commercial-v1");
        UUID owner=UUID.randomUUID(),key=UUID.randomUUID();
        assertThrows(ResponseStatusException.class,()->gate.analyze(owner,key,SimulatedBilling.NOTICE,new ByteArrayInputStream(jpeg())));
        verifyNoInteractions(bridge,model);
        when(model.localInputUpperBound(any())).thenReturn(2000);
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT)).when(bridge).reservePlus(owner,key);
        assertThrows(ResponseStatusException.class,()->gate.analyze(owner,key,"photo-commercial-v1",new ByteArrayInputStream(jpeg())));
        verify(bridge).reservePlus(owner,key);
        verify(model,never()).analyze(any(),anyInt());
    }
}
