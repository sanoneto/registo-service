package com.aneto.registo_horas_service.nutrition.diary;

import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Commercial calls only. No raw image, JWT or user ID reaches the model adapter. */
final class NutritionPhotoGate {
    record Tariff(BigDecimal inputPerMillionEur, BigDecimal outputPerMillionEur, Instant validUntil) {}
    static final int MAX_FOODS=20;
    static final int OUTPUT_LIMIT=1152;
    record Detection(String name,Integer foodId,int grams) {}
    record Outcome(int input,int output,List<Detection> suggestions) {}
    interface Provider {
        int localInputUpperBound(byte[] jpeg);
        Outcome analyze(byte[] jpeg,int maxOutputTokens) throws IOException;
    }
    interface Budget {
        int maxMicro();
        void reservePlus(UUID actor,UUID request);
        void settlePlus(UUID actor,UUID request,int input,int output,long cost,boolean exceeded);
    }
    private final Budget billing;
    private final Provider provider;
    private final Tariff tariff;
    private final String approvedNotice;

    NutritionPhotoGate(NutritionBillingBridge billing,Provider provider,Tariff tariff,String approvedNotice) {
        this(new Budget() {
            public int maxMicro(){return 5000;}
            public void reservePlus(UUID id,UUID request){billing.reservePlus(id,request);}
            public void settlePlus(UUID id,UUID request,int in,int out,long cost,boolean exceeded){
                billing.settlePlus(id,request,in,out,cost);
            }
        },provider,tariff,approvedNotice);
    }

    NutritionPhotoGate(Budget billing,Provider provider,Tariff tariff,String approvedNotice) {
        this.billing=billing;
        this.provider=provider;
        this.tariff=tariff;
        this.approvedNotice=approvedNotice;
    }

    static void checkCost(Tariff rate,int tokens,Instant now) {
        checkCost(rate,tokens,now,5000);
    }

    private static void checkCost(Tariff rate,int tokens,Instant now,int limit) {
        // Tax and FX inclusive upper bounds, including any thinking tokens.
        if(rate==null || !rate.validUntil().isAfter(now.plusSeconds(60)) || tokens<=0
                || rate.inputPerMillionEur().signum()<=0 || rate.outputPerMillionEur().signum()<=0
                || rate.inputPerMillionEur().multiply(BigDecimal.valueOf(tokens))
                    .add(rate.outputPerMillionEur().multiply(BigDecimal.valueOf(OUTPUT_LIMIT)))
                    .compareTo(BigDecimal.valueOf(limit))>0)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    List<Detection> analyze(UUID owner,UUID key,String acceptedNotice,InputStream image) throws IOException {
        if(approvedNotice==null || approvedNotice.isBlank() || !approvedNotice.equals(acceptedNotice)
                || SimulatedBilling.NOTICE.equals(acceptedNotice))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        byte[] clean=sanitize(image);
        try {
            checkCost(tariff,1,Instant.now());
            int tokens=provider.localInputUpperBound(clean);
            checkCost(tariff,tokens,Instant.now(),billing.maxMicro());
            billing.reservePlus(owner,key);
            checkCost(tariff,tokens,Instant.now(),billing.maxMicro());
            Outcome usage=provider.analyze(clean,OUTPUT_LIMIT);
            if(usage==null || usage.input()<=0 || usage.output()<0)
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            long cost=tariff.inputPerMillionEur().multiply(BigDecimal.valueOf(usage.input()))
                    .add(tariff.outputPerMillionEur().multiply(BigDecimal.valueOf(usage.output())))
                    .setScale(0,java.math.RoundingMode.CEILING).longValueExact();
            boolean exceeded=cost>billing.maxMicro() || usage.input()>tokens || usage.output()>OUTPUT_LIMIT;
            billing.settlePlus(owner,key,usage.input(),usage.output(),cost,exceeded);
            if(exceeded)
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            var results=usage.suggestions();
            if(results==null || results.isEmpty() || results.size()>MAX_FOODS
                    || results.stream().anyMatch(result -> result==null
                    || result.grams()<=0 || result.grams()>5000 || result.name()==null || result.name().isBlank()))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
            return results;
        } finally {java.util.Arrays.fill(clean,(byte)0);}
    }

    static byte[] sanitize(InputStream body) throws IOException {
        byte[] raw=body.readNBytes(4194305);
        if(raw.length>4194304 || raw.length<4 || raw[0]!=(byte)0xff || raw[1]!=(byte)0xd8)
            throw new IllegalArgumentException("Invalid JPEG");
        var reader=ImageIO.getImageReadersByFormatName("JPEG").next();
        var writer=ImageIO.getImageWritersByFormatName("JPEG").next();
        var result=new ByteArrayOutputStream();
        try(var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(raw));
            var out=new MemoryCacheImageOutputStream(result)) {
            reader.setInput(in,true,true);
            int w=reader.getWidth(0), h=reader.getHeight(0);
            if(w<32 || h<32 || w>4096 || h>4096 || (long)w*h>12000000)
                throw new IllegalArgumentException("Invalid dimensions");
            double scale=Math.min(1,768.0/Math.max(w,h));
            var rgb=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_RGB);
            var g=rgb.createGraphics();
            try {g.drawImage(reader.read(0),0,0,rgb.getWidth(),rgb.getHeight(),null);}
            finally {g.dispose();}
            writer.setOutput(out);
            writer.write(rgb);
            out.flush();
            return result.toByteArray();
        } finally {reader.dispose();writer.dispose();java.util.Arrays.fill(raw,(byte)0);}
    }
}
