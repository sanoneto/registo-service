package com.aneto.registo_horas_service.planos.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class StudioMedia {
    public record Row(long id, String name, String file, double duration, String sha256) {}
    private static final List<String> HEADER = List.of("exercise_id","exercise_name","filename","review_file","status","duration","sha256");
    private StudioMedia() {}

    public static Row parse(String manifest) throws IOException {
        if (manifest.length()>4096) throw new IllegalArgumentException();
        try (var parser=CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build()
                .parse(new StringReader(manifest.replaceFirst("^\uFEFF","")))) {
            var rows=parser.getRecords();
            if (!parser.getHeaderNames().equals(HEADER)||rows.size()!=1) throw new IllegalArgumentException();
            var r=rows.getFirst();
            if (!r.isConsistent() || !"PENDING_PROFESSIONAL_REVIEW".equals(r.get("status"))) throw new IllegalArgumentException();
            var file=r.get("filename");
            var sha=r.get("sha256").toLowerCase(Locale.ROOT);
            double duration=Double.parseDouble(r.get("duration"));
            if (!file.matches("[^/\\\\:]{1,180}[.]mp4") || !sha.matches("[a-f0-9]{64}") ||
                !Double.isFinite(duration)||duration<0.5||duration>180) throw new IllegalArgumentException();
            return new Row(Long.parseLong(r.get("exercise_id")),r.get("exercise_name"),file,duration,sha);
        }
    }

    static String digest(byte[] bytes) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }

    public static byte[] validate(Row row, MultipartFile video) throws IOException, InterruptedException {
        if (!row.file().equals(video.getOriginalFilename())||!"video/mp4".equals(video.getContentType())
            || video.getSize()>64L*1024*1024) throw new IllegalArgumentException();
        return validateBytes(row,video.getBytes());
    }

    // Big-endian UTF-8 metadata length, JSON metadata, then exactly the declared MP4 bytes.
    private record Metadata(String manifest, String filename, String type) {}
    public record Upload(Row row, byte[] bytes) {}

    public static Upload readUpload(InputStream input, long size) throws IOException, InterruptedException {
        final int maxFile = 64 * 1024 * 1024;
        final int maxMetadata = 32 * 1024;
        if (size < 37 || size > maxFile + maxMetadata + 4) throw new IllegalArgumentException();
        var stream = new DataInputStream(input);
        int length = stream.readInt();
        long remaining = size - 4 - length;
        if (length <= 0 || length > maxMetadata || remaining < 32 || remaining > maxFile)
            throw new IllegalArgumentException();
        var meta = new ObjectMapper().readerFor(Metadata.class)
                .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .<Metadata>readValue(stream.readNBytes(length));
        if (meta == null || meta.manifest() == null || !"video/mp4".equals(meta.type()))
            throw new IllegalArgumentException();
        var row = parse(meta.manifest());
        if (!row.file().equals(meta.filename())) throw new IllegalArgumentException();
        var bytes = new byte[(int) remaining];
        stream.readFully(bytes);
        if (stream.read() != -1) throw new IllegalArgumentException();
        return new Upload(row, validateBytes(row, bytes));
    }
    private static byte[] validateBytes(Row row, byte[] bytes) throws IOException, InterruptedException {
        if (!digest(bytes).equals(row.sha256()) || bytes.length<32 ||
            !new String(bytes,4,4,java.nio.charset.StandardCharsets.US_ASCII).equals("ftyp")) throw new IllegalArgumentException();
        var input=Files.createTempFile("studio-", ".mp4");
        try {
            Files.write(input,bytes);
            var p=new ProcessBuilder("ffprobe","-v","error","-protocol_whitelist","file","-f","mov",
                "-show_entries","format=duration:stream=codec_type,codec_name,profile,level,width,height,pix_fmt,avg_frame_rate,sample_rate",
                "-of","json",input.toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if(!p.waitFor(12,TimeUnit.SECONDS)||p.exitValue()!=0) throw new IllegalArgumentException();
                var doc=new ObjectMapper().readTree(p.getInputStream());
                var streams=doc.path("streams");
                var v=streams.path(0);
                if (streams.size()==2 && v.path("codec_type").asText().equals("audio")) v=streams.path(1);
                var a=streams.path(v==streams.path(0)?1:0);
                double actual=doc.path("format").path("duration").asDouble(-1);
                if(streams.size()!=2 || !"h264".equals(v.path("codec_name").asText()) ||
                   !"High".equals(v.path("profile").asText()) || v.path("level").asInt()!=40 ||
                   v.path("width").asInt()!=1920||v.path("height").asInt()!=1080 ||
                   !"yuv420p".equals(v.path("pix_fmt").asText())||!"24/1".equals(v.path("avg_frame_rate").asText()) ||
                   !"aac".equals(a.path("codec_name").asText())||a.path("sample_rate").asInt()!=48000 ||
                   !Double.isFinite(actual)||actual>180||Math.abs(row.duration()-actual)>0.1) throw new IllegalArgumentException();
                return bytes;
            } finally {p.destroyForcibly();}
        } finally {Files.deleteIfExists(input);}
    }
}
