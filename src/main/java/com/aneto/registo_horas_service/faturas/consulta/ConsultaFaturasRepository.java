package com.aneto.registo_horas_service.faturas.consulta;

import com.aneto.registo_horas_service.faturas.modelos.Fatura;
import com.aneto.registo_horas_service.faturas.modelos.FaturaIva;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.*;

import static com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.*;

@Repository
@RequiredArgsConstructor
public class ConsultaFaturasRepository {
    private final EntityManager em;

    public static Specification<Fatura> especificacao(UUID empresa, FiltroFaturas filtro) {
        return (f, query, cb) -> {
            List<Predicate> partes = new ArrayList<>();
            partes.add(cb.equal(f.get("empresaId"), empresa));
            partes.add(cb.greaterThanOrEqualTo(f.get("dataEmissao"), filtro.inicio()));
            partes.add(cb.lessThan(f.get("dataEmissao"), filtro.fim().plusDays(1)));
            if (filtro.fornecedor() != null) partes.add(contem(cb, f.get("nomeEmitente"), filtro.fornecedor()));
            if (filtro.nif() != null) partes.add(contem(cb, f.get("nifEmitente"), filtro.nif()));
            if (filtro.categoria() != null) {
                partes.add(cb.equal(cb.lower(f.get("categoria")), filtro.categoria().toLowerCase(Locale.ROOT)));
            }
            if (filtro.tipo() != null) partes.add(cb.equal(f.get("tipo"), filtro.tipo()));
            if (filtro.estado() == FiltroFaturas.Estado.CLASSIFICADA) partes.add(cb.isNotNull(f.get("categoria")));
            if (filtro.estado() == FiltroFaturas.Estado.POR_CLASSIFICAR) partes.add(cb.isNull(f.get("categoria")));
            if (filtro.pesquisa() != null) partes.add(cb.or(
                    contem(cb, f.get("numero"), filtro.pesquisa()),
                    contem(cb, f.get("numeroNormalizado"), filtro.pesquisa().replaceAll("\\s+", "")),
                    contem(cb, f.get("atcud"), filtro.pesquisa())));
            return cb.and(partes.toArray(Predicate[]::new));
        };
    }

    private static Predicate contem(CriteriaBuilder cb, Expression<String> campo, String termo) {
        String literal = termo.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return cb.like(cb.lower(campo), "%" + literal + "%", '\\');
    }

    public Totais totais(Specification<Fatura> filtro) {
        var cb = em.getCriteriaBuilder();
        var montantes = cb.createTupleQuery();
        Root<Fatura> f = montantes.from(Fatura.class);
        Path<String> moeda = f.get("moeda");
        montantes.multiselect(moeda, cb.count(f), cb.sum(f.<BigDecimal>get("total")), cb.sum(f.<BigDecimal>get("iva")))
                .where(filtro.toPredicate(f, montantes, cb)).groupBy(moeda).orderBy(cb.asc(moeda));
        List<Total> porMoeda = em.createQuery(montantes).getResultList().stream().map(t -> {
            BigDecimal bruto = t.get(2, BigDecimal.class);
            BigDecimal iva = t.get(3, BigDecimal.class);
            return new Total(t.get(0, String.class), t.get(1, Long.class), bruto.subtract(iva), iva, bruto);
        }).toList();

        var impostos = cb.createTupleQuery();
        Root<Fatura> doc = impostos.from(Fatura.class);
        Root<FaturaIva> i = impostos.from(FaturaIva.class);
        var m = doc.<String>get("moeda");
        var regiao = i.<String>get("regiao");
        var regime = i.<String>get("regime");
        var taxa = i.<BigDecimal>get("taxa");
        impostos.multiselect(m, regiao, regime, taxa, cb.sum(i.<BigDecimal>get("base")), cb.sum(i.<BigDecimal>get("imposto")))
                .where(filtro.toPredicate(doc, impostos, cb), cb.equal(i.get("faturaId"), doc.get("id")),
                        cb.equal(i.get("empresaId"), doc.get("empresaId")))
                .groupBy(m, regiao, regime, taxa).orderBy(cb.asc(m), cb.asc(regiao), cb.asc(regime), cb.asc(taxa));
        List<TotalIva> discriminacao = new ArrayList<>(em.createQuery(impostos).getResultList().stream()
                .map(t -> new TotalIva(t.get(0, String.class), new Iva(t.get(1, String.class), t.get(2, String.class),
                        t.get(3, BigDecimal.class), t.get(4, BigDecimal.class), t.get(5, BigDecimal.class)))).toList());
        return reconciliar(porMoeda, discriminacao);
    }

    public static Totais reconciliar(List<Total> moedas, List<TotalIva> detalhes) {
        var linhas = new ArrayList<>(detalhes);
        Map<String, BigDecimal> somas = new HashMap<>();
        detalhes.forEach(l -> somas.merge(l.moeda(), l.parcela().imposto(), BigDecimal::add));
        for (Total total : moedas) {
            BigDecimal residual = total.iva().subtract(somas.getOrDefault(total.moeda(), BigDecimal.ZERO));
            if (residual.signum() != 0) {
                linhas.add(new TotalIva(total.moeda(), new Iva(null, "SEM DISCRIMINAÇÃO", null, null, residual)));
            }
        }
        return new Totais(moedas, List.copyOf(linhas));
    }
}
