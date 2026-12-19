package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.*;
import com.aneto.registo_horas_service.faturas.consulta.ConsultaFaturasRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

public record LoteContabilistico(UUID id, String empresa, String nifEmpresa, LocalDate inicio, LocalDate fim,
                                Instant geracao, OpcoesCsv csv, List<Item> itens) {
    public record Original(UUID id, int ordem, String tipo, int tamanho, String sha256, String chave) {}
    public record Item(Linha fatura, List<Iva> iva, List<Original> originais) {}
    public record Grupo(String moeda, String chave, String designacao, long quantidade, BigDecimal semIva,
                        BigDecimal iva, BigDecimal total) {}
    private record ChaveIva(String moeda, String regiao, String regime, BigDecimal taxa) {}
    private record ChaveGrupo(String moeda, String chave) {}

    public Totais totais() {
        var moedas = new TreeMap<String, Grupo>();
        var impostos = new LinkedHashMap<ChaveIva, Iva>();
        for (Item item : itens) {
            Linha f = item.fatura();
            moedas.merge(f.moeda(), grupo(f, f.moeda(), f.moeda()), LoteContabilistico::somar);
            for (Iva p : item.iva()) {
                BigDecimal taxa = p.taxa() == null ? null : p.taxa().stripTrailingZeros();
                impostos.merge(new ChaveIva(f.moeda(), p.regiao(), p.regime(), taxa), p, (a, b) ->
                        new Iva(a.regiao(), a.regime(), a.taxa(), a.base().add(b.base()), a.imposto().add(b.imposto())));
            }
        }
        var totais = moedas.values().stream().map(g -> new Total(g.moeda(), g.quantidade(), g.semIva(), g.iva(), g.total())).toList();
        var linhas = impostos.entrySet().stream().map(e -> new TotalIva(e.getKey().moeda(), e.getValue())).toList();
        return ConsultaFaturasRepository.reconciliar(totais, linhas);
    }

    public List<Grupo> agrupar(boolean fornecedores) {
        Map<ChaveGrupo, Grupo> grupos = new LinkedHashMap<>();
        for (Item item : itens) {
            Linha f = item.fatura();
            String chave = fornecedores ? f.pais() + " " + f.nif() : Objects.toString(f.categoria(), "Sem categoria");
            String designacao = fornecedores ? Objects.toString(f.fornecedor(), chave) : chave;
            grupos.merge(new ChaveGrupo(f.moeda(), chave), grupo(f, chave, designacao), LoteContabilistico::somar);
        }
        return grupos.values().stream().sorted(Comparator.comparing(Grupo::moeda).thenComparing(Grupo::chave)).toList();
    }

    private static Grupo grupo(Linha f, String chave, String designacao) {
        return new Grupo(f.moeda(), chave, designacao, 1, f.semIva(), f.iva(), f.comIva());
    }

    private static Grupo somar(Grupo a, Grupo b) {
        return new Grupo(a.moeda(), a.chave(), a.designacao(), a.quantidade() + b.quantidade(),
                a.semIva().add(b.semIva()), a.iva().add(b.iva()), a.total().add(b.total()));
    }
}
