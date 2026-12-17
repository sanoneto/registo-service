package com.aneto.registo_horas_service.planos.mapper;

import com.aneto.registo_horas_service.planos.service.CloudflareReference;
import java.util.regex.Pattern;

/** Only validate stored references. Never infer a media key from an exercise name. */
public final class ExerciseVideoMapper {
    private ExerciseVideoMapper(){}
    private static final String CDN="https://cdn.liveproact.com";
    private static final Pattern YOUTUBE=Pattern.compile("https://(?:(?:www[.])?youtube[.]com/(?:watch[?]v=|shorts/|embed/)|youtu[.]be/)([a-zA-Z0-9_-]{11})");
    public static String key(String raw){
        if(raw==null)return "";
        var yt=YOUTUBE.matcher(raw);
        if(yt.matches())return "yt:"+yt.group(1);
        return CloudflareReference.safe(raw);
    }
    public static String resolve(String raw,String base){
        String key=key(raw);
        if(key.isEmpty())return "";
        if(raw.startsWith("https://"))return raw;
        if(!CDN.equals(base) && !(CDN+"/").equals(base))return "";
        return java.net.URI.create(base).resolve(key.replace(" ","%20")).toString();
    }
}