package com.aneto.registo_horas_service.security;

import java.io.IOException;
import java.time.Instant;
import java.util.HexFormat;
import java.security.MessageDigest;

final class CoachFreeOnlyCheck {
    public static void main(String[] args) throws Exception {
        byte[] key=("AQ."+"x".repeat(50)).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var pin=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key));
        long now=Instant.now().getEpochSecond();
        String mode="FREE_ONLY", billing="UNLINKED";
        new CoachFreeOnly.Check(mode,billing,now,pin).requireFree(key);
        for(var bad:java.util.List.of(
                new CoachFreeOnly.Check("PAID",billing,now,pin),
                new CoachFreeOnly.Check(mode,"LINKED",now,pin),
                new CoachFreeOnly.Check(mode,"UNKNOWN",now,pin),
                new CoachFreeOnly.Check(mode,billing,now-181,pin),
                new CoachFreeOnly.Check(mode,billing,now+60,pin),
                new CoachFreeOnly.Check(mode,billing,now,"00".repeat(32)))){
            try{bad.requireFree(key);throw new AssertionError();}
            catch(IOException expected){}
        }
        var req=CoachPilotHttps.request(CoachGeminiPilot.Fixture.FULL,key);
        if(!req.uri().equals(CoachGeminiPilot.ENDPOINT) || key[0]!=0) throw new AssertionError();
        System.out.println("FREE_ONLY checks OK");
    }
}
