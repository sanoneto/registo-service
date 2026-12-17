package com.aneto.registo_horas_service.planos.service;

public final class CloudflareReference {
    private CloudflareReference(){}
    private static final String CDN="https://cdn.liveproact.com/";
    public static String safe(String value){
        if(value==null || value.length()>255)return "";
        String path=value.startsWith(CDN)?value.substring(CDN.length()):value;
        return path.matches("exercicios/(?:[\\p{L}\\p{M}0-9_ -]|%20)+[.]mp4")?path:"";
    }
}