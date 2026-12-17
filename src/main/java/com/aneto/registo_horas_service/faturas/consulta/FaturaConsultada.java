package com.aneto.registo_horas_service.faturas.consulta;

import com.aneto.registo_horas_service.faturas.modelos.DocumentoFatura;
import com.aneto.registo_horas_service.faturas.modelos.Fatura;
import com.aneto.registo_horas_service.faturas.modelos.FaturaIva;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class FaturaConsultada {
    private FaturaConsultada() {}

    public record Linha(UUID id, LocalDate data, String pais, String nif, String fornecedor,
                        String categoria, String tipo, String numero, String atcud, String moeda,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal semIva,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal iva,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal comIva) {
        public static Linha de(Fatura f) {
            return new Linha(f.getId(), f.getDataEmissao(), f.getPaisEmitente(), f.getNifEmitente(), f.getNomeEmitente(),
                    f.getCategoria(), f.getTipo(), f.getNumero(), f.getAtcud(), f.getMoeda(),
                    f.getTotal().subtract(f.getIva()), f.getIva(), f.getTotal());
        }
    }

    public record Iva(String regiao, String regime,
                      @JsonSerialize(using = ToStringSerializer.class) BigDecimal taxa,
                      @JsonSerialize(using = ToStringSerializer.class) BigDecimal base,
                      @JsonSerialize(using = ToStringSerializer.class) BigDecimal imposto) {
        public static Iva de(FaturaIva p) {
            return new Iva(p.getRegiao(), p.getRegime(), p.getTaxa(), p.getBase(), p.getImposto());
        }
    }

    public record Documento(UUID id, int ordem, String tipo, int paginas, int tamanho, String sha256) {
        public static Documento de(DocumentoFatura d) {
            return new Documento(d.getId(), d.getOrdem(), d.getTipo(), d.getPaginas(), d.getTamanho(), d.getSha256());
        }
    }

    public record Detalhe(Linha fatura, List<Iva> discriminacao, List<Documento> documentos) {}
    public record Pagina(List<Linha> faturas, long total, int pagina, int tamanho, int paginas) {}

    public record Total(String moeda, long faturas,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal semIva,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal iva,
                        @JsonSerialize(using = ToStringSerializer.class) BigDecimal comIva) {}
    public record TotalIva(String moeda, Iva parcela) {}
    public record Totais(List<Total> moedas, List<TotalIva> discriminacao) {}
    public record Resultado(Pagina pagina, Totais totais) {}
}
