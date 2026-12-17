package com.aneto.registo_horas_service.faturas.envios;

import java.time.*;

public final class CalendarioContabilistico {
    public static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private CalendarioContabilistico() {}
    public enum Periodicidade { MANUAL, MENSAL, TRIMESTRAL, ANUAL }
    public record Periodo(LocalDate inicio, LocalDate fim, LocalDate diaPrevisto) {
        public String chave(Periodicidade frequencia) { return frequencia.name() + "/" + inicio; }
    }

    public static Periodo periodoFechado(Periodicidade frequencia, Instant agora, int dia) {
        if (frequencia == null || frequencia == Periodicidade.MANUAL) return null;
        LocalDate hoje = agora.atZone(LISBOA).toLocalDate();
        int quantidade = switch (frequencia) {
            case MENSAL -> 1;
            case TRIMESTRAL -> 3;
            case ANUAL -> 12;
            default -> throw new IllegalArgumentException("Periodicidade inválida.");
        };
        if (dia < 1 || dia > 31) throw new IllegalArgumentException("Dia inválido.");
        LocalDate principio = LocalDate.of(hoje.getYear(), 1 + ((hoje.getMonthValue() - 1) / quantidade) * quantidade, 1);
        return new Periodo(principio.minusMonths(quantidade), principio.minusDays(1),
                principio.withDayOfMonth(Math.min(dia, principio.lengthOfMonth())));
    }

    public static boolean registoPosterior(Instant confirmacao, LocalDate fim) {
        return !confirmacao.isBefore(fim.plusDays(1).atStartOfDay(LISBOA).toInstant());
    }
}
