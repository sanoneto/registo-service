package com.aneto.registo_horas_service.planos.dto.response;

import java.util.List;

public record SessionGuide(int version, String level, String protocol, int totalSeconds, List<Phase> phases) {
    public record Phase(String key, int seconds, String instruction, List<Integer> indices) {}
}
