package com.aneto.registo_horas_service.faturas.consulta;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.service.DadosFiscais;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

public record FiltroFaturas(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
        String fornecedor, String nif, String categoria, String tipo, Estado estado, String pesquisa) {
    public enum Estado { CONFIRMADA, CLASSIFICADA, POR_CLASSIFICAR }

    public FiltroFaturas validar() {
        if (inicio == null || fim == null || fim.isBefore(inicio) || inicio.getYear() < 1900 || fim.getYear() > 9998
                || ChronoUnit.DAYS.between(inicio, fim) > 1826) {
            throw FaturaPedidoException.invalido("Indique um intervalo de datas válido de até cinco anos.");
        }
        String tipoValidado = texto(tipo, 2);
        if (tipoValidado != null) {
            tipoValidado = tipoValidado.toUpperCase(Locale.ROOT);
            if (!DadosFiscais.TIPOS.contains(tipoValidado)) throw FaturaPedidoException.invalido("Tipo fiscal inválido.");
        }
        String nifValidado = texto(nif, 40);
        if (nifValidado != null) {
            nifValidado = nifValidado.replaceAll("[.\\s-]", "").replaceFirst("(?i)^PT(?=\\d)", "");
            if (!nifValidado.matches("[A-Za-z0-9]{1,32}")) throw FaturaPedidoException.invalido("NIF inválido.");
        }
        return new FiltroFaturas(inicio, fim, texto(fornecedor, 200), nifValidado, texto(categoria, 80),
                tipoValidado, estado == null ? Estado.CONFIRMADA : estado, texto(pesquisa, 120));
    }

    static String texto(String valor, int maximo) {
        if (valor == null || valor.isBlank()) return null;
        String limpo = valor.strip();
        if (limpo.length() > maximo || limpo.chars().anyMatch(Character::isISOControl)) {
            throw FaturaPedidoException.invalido("Um dos campos contém caracteres inválidos ou excede o limite.");
        }
        return limpo;
    }
}
