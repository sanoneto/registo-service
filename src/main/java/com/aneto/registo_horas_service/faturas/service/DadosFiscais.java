package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal.Fonte;
import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal.ParcelaIva;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class DadosFiscais {
    public static final Set<String> TIPOS = Set.of("FT", "FS", "FR", "NC", "ND");
    private static final Set<String> PAISES = Set.of(Locale.getISOCountries());
    private static final String VALOR = "([-+]?\\d[\\d.\\u00a0 ]*,\\d{2,4}|[-+]?\\d{1,15}\\.\\d{2,4})";
    private static final String ENTRE_ROTULO_E_VALOR = "\\h*[:=]?\\h*(?:\\R\\h*)?(?:EUR\\h*|€\\h*)?";
    private static final Pattern TOTAL = Pattern.compile("(?im)^\\h*(?:total\\h+(?:geral|a\\h+pagar|documento|com\\h+iva)|valor\\h+a\\h+pagar|total)" + ENTRE_ROTULO_E_VALOR + VALOR + "\\h*(?:€|[A-Z]{3})?\\h*$");
    private static final Pattern IVA = Pattern.compile("(?im)^\\h*(?:total\\h+(?:de\\h+)?iva|iva\\h+total|iva)" + ENTRE_ROTULO_E_VALOR + VALOR + "\\h*(?:€|[A-Z]{3})?\\h*$");
    private static final Pattern NIF_EMITENTE = Pattern.compile("(?im)\\b(?:NIF|NIPC|contribuinte)\\h*(?:(?:do\\h+)?(?:emitente|fornecedor)\\h*)[:.]?\\h*(?:PT\\h*)?(\\d{9})\\b");
    private static final Pattern NIF = Pattern.compile("(?im)\\b(?:NIF|NIPC|contribuinte)\\h*[:.]?\\h*(?:PT\\h*)?(\\d{9})\\b");
    private static final Pattern ADQUIRENTE = Pattern.compile("(?im)\\b(?:NIF|contribuinte)\\h+(?:(?:do\\h+)?(?:adquirente|cliente))\\h*[:.]?\\h*(?:PT\\h*)?(\\d{9})\\b");
    private static final Pattern NOME = Pattern.compile("(?im)^\\h*(?:emitente|fornecedor)\\h*:\\h*([^\\r\\n]{2,200})");
    private static final Pattern EMPRESA_CABECALHO = Pattern.compile(
            "(?iu)^[\\p{L}][\\p{L}\\p{M}\\p{N} &.,'’()-]{2,188}\\h+(?:Lda\\.?|S\\.\\h*A\\.?|S\\.\\h*U\\.\\h*Q\\.?|Unipessoal)\\h*$");
    private static final Pattern ATCUD = Pattern.compile("(?im)\\bATCUD\\h*:?\\h*([A-Z0-9]{4,}-[0-9]+)\\b");
    private static final String NUMERO_SERIE = "([\\w.-]+\\h*/\\h*\\d+)";
    private static final Pattern NUMERO = Pattern.compile("(?im)^\\h*(FT|FS|FR|NC|ND)\\h+" + NUMERO_SERIE + "\\b");
    private static final Pattern NUMERO_COM_ROTULO = Pattern.compile(
            "(?im)^\\h*(fatura\\h+simplificada|fatura[- ]recibo|fatura|nota\\h+de\\h+cr[eé]dito|nota\\h+de\\h+d[eé]bito)"
                    + "\\h*(?:n[.º°o\\h]*|n[uú]mero)?\\h*[:#]?\\h*(?:(?:FT|FS|FR|NC|ND)\\h+)?" + NUMERO_SERIE + "\\b");
    private static final Pattern DATA = Pattern.compile("(?im)\\b(?:data(?:\\h+de\\h+emiss[aã]o|\\h*/\\h*hora)?|emiss[aã]o)"
            + "\\h*[:.]?\\h*(\\d{4}-\\d{2}-\\d{2}|\\d{2}[-/.]\\d{2}[-/.]\\d{4})\\b");
    private static final Pattern MOEDA = Pattern.compile("(?im)\\b(?:moeda|currency)\\h*[:.]?\\h*([A-Z]{3})\\b");

    public Fonte qr(String texto) {
        if (texto == null || texto.isBlank() || texto.length() > 4000) return null;
        Map<String, String> brutos = new HashMap<>();
        for (String parte : texto.trim().split("\\*")) {
            int separador = parte.indexOf(':');
            if (separador < 1) continue;
            String chave = parte.substring(0, separador).trim();
            if (chave.matches("[A-S][1-8]?") &&
                    brutos.putIfAbsent(chave, parte.substring(separador + 1).trim()) != null) return null;
        }
        try {
            String nif = brutos.getOrDefault("A", "");
            String tipo = brutos.getOrDefault("D", "");
            String numero = brutos.getOrDefault("G", "");
            String estado = brutos.getOrDefault("E", "");
            if (!nif.matches("\\d{9}") || !TIPOS.contains(tipo) || numero.isBlank() || numero.length() > 120
                    || !Set.of("N", "R").contains(estado)) return null;
            var campos = new LinkedHashMap<String, String>();
            campos.put("paisEmitente", "PT");
            campos.put("nifEmitente", nif);
            copiar(campos, "nifAdquirente", brutos.get("B"));
            campos.put("tipo", tipo);
            campos.put("numero", numero);
            String atcud = brutos.get("H");
            if (atcud != null && !atcud.equals("0") && atcud.length() <= 70) copiar(campos, "atcud", atcud);
            campos.put("dataEmissao", LocalDate.parse(brutos.getOrDefault("F", ""), DateTimeFormatter.BASIC_ISO_DATE).toString());
            boolean credito = "NC".equals(tipo);
            if (brutos.containsKey("O")) campos.put("total", sinal(decimalQr(brutos.get("O")), credito).toPlainString());
            var parcelas = new ArrayList<ParcelaIva>();
            boolean detalheIncompleto = false;
            for (String grupo : List.of("I", "J", "K")) {
                String regiao = brutos.get(grupo + "1");
                if (regiao == null || !regiao.matches("[A-Z]{2}(-[A-Z]{2})?")) continue;
                for (int indice : List.of(3, 5, 7)) {
                    if (brutos.containsKey(grupo + indice) != brutos.containsKey(grupo + (indice + 1))) {
                        detalheIncompleto = true;
                    }
                }
                parcelaQr(brutos, parcelas, grupo, regiao, 2, "ISENTO", credito);
                parcelaQr(brutos, parcelas, grupo, regiao, 3, "REDUZIDO", credito);
                parcelaQr(brutos, parcelas, grupo, regiao, 5, "INTERMEDIO", credito);
                parcelaQr(brutos, parcelas, grupo, regiao, 7, "NORMAL", credito);
            }
            BigDecimal iva = parcelas.stream().map(ParcelaIva::imposto).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (detalheIncompleto) parcelas.clear();
            if (parcelas.stream().anyMatch(p -> !"ISENTO".equals(p.regime()))) {
                campos.put("iva", iva.toPlainString());
            } else if (brutos.containsKey("N")) {
                var declarado = sinal(decimalQr(brutos.get("N")).subtract(decimalQr(brutos.getOrDefault("M", "0"))), credito);
                campos.put("iva", declarado.toPlainString());
            }
            return new Fonte("QR", campos, parcelas);
        } catch (IllegalArgumentException | DateTimeParseException erro) {
            return null;
        }
    }

    private void parcelaQr(Map<String, String> campos, List<ParcelaIva> destino, String grupo, String regiao,
                           int indice, String regime, boolean credito) {
        String base = campos.get(grupo + indice);
        if (base == null) return;
        String valorImposto = campos.get(grupo + (indice + 1));
        if (!"ISENTO".equals(regime) && valorImposto == null) return;
        BigDecimal imposto = "ISENTO".equals(regime) ? BigDecimal.ZERO : decimalQr(valorImposto);
        destino.add(new ParcelaIva(regiao, regime, "ISENTO".equals(regime) ? BigDecimal.ZERO : null,
                sinal(decimalQr(base), credito), sinal(imposto, credito)));
    }

    private static BigDecimal decimalQr(String valor) {
        if (valor == null || !valor.matches("-?\\d{1,15}(\\.\\d{1,4})?")) throw new IllegalArgumentException();
        return new BigDecimal(valor);
    }

    public Fonte texto(String origem, String texto) {
        texto = Normalizer.normalize(texto, Normalizer.Form.NFKC);
        Map<String, String> campos = new LinkedHashMap<>();
        capturar(campos, "nomeEmitente", NOME, texto);
        capturar(campos, "nifEmitente", NIF_EMITENTE, texto);
        capturar(campos, "nifAdquirente", ADQUIRENTE, texto);
        if (!campos.containsKey("nifEmitente")) {
            List<String> candidatos = NIF.matcher(texto).results().map(m -> m.group(1)).distinct().limit(2).toList();
            if (candidatos.size() == 1 && !candidatos.getFirst().equals(campos.get("nifAdquirente"))) {
                campos.put("nifEmitente", candidatos.getFirst());
            }
        }
        sugerirNomeNoCabecalho(campos, texto);
        capturar(campos, "atcud", ATCUD, texto);
        capturar(campos, "moeda", MOEDA, texto);
        if (!campos.containsKey("moeda") && texto.contains("€")) campos.put("moeda", "EUR");
        var numero = NUMERO.matcher(texto);
        if (numero.find()) {
            campos.put("tipo", numero.group(1).toUpperCase(Locale.ROOT));
            campos.put("numero", numero.group(2).replaceAll("\\h", ""));
        } else {
            var rotulo = NUMERO_COM_ROTULO.matcher(texto);
            if (rotulo.find()) {
                var tipo = rotulo.group(1).toLowerCase(Locale.ROOT).replaceAll("\\h+", " ");
                campos.put("tipo", switch (tipo) {
                    case "fatura simplificada" -> "FS";
                    case "fatura-recibo", "fatura recibo" -> "FR";
                    case "nota de crédito", "nota de credito" -> "NC";
                    case "nota de débito", "nota de debito" -> "ND";
                    default -> "FT";
                });
                campos.put("numero", rotulo.group(2).replaceAll("\\h", ""));
            }
        }
        var data = DATA.matcher(texto);
        if (data.find()) {
            String valor = data.group(1).replace('-', '/').replace('.', '/');
            try {
                campos.put("dataEmissao", (valor.charAt(4) == '/'
                        ? LocalDate.parse(data.group(1))
                        : LocalDate.parse(valor, DateTimeFormatter.ofPattern("dd/MM/uuuu")
                        .withResolverStyle(java.time.format.ResolverStyle.STRICT))).toString());
            } catch (DateTimeParseException ignored) {
                // A data será preenchida na revisão.
            }
        }
        encontrarValor(campos, "total", TOTAL, texto);
        encontrarValor(campos, "iva", IVA, texto);
        return new Fonte(origem, campos, List.of());
    }

    private static void sugerirNomeNoCabecalho(Map<String, String> campos, String texto) {
        String nif = campos.get("nifEmitente");
        if (nif == null || campos.containsKey("nomeEmitente")) return;

        List<String> linhas = texto.lines().limit(16).map(String::strip).filter(linha -> !linha.isEmpty()).toList();
        var rotuloNif = Pattern.compile("(?iu)^(?:NIF|NIPC|contribuinte)\\h*(?:(?:do\\h+)?(?:emitente|fornecedor)\\h*)?[:.]?\\h*(?:PT\\h*)?"
                + nif + "(?:\\h|$)");
        for (int i = 1; i < linhas.size(); i++) {
            if (!rotuloNif.matcher(linhas.get(i)).find()) continue;
            String anterior = linhas.get(i - 1);
            if (anterior.length() <= 200 && EMPRESA_CABECALHO.matcher(anterior).matches()) {
                campos.put("nomeEmitente", anterior);
            }
            return;
        }
    }

    private static void capturar(Map<String, String> campos, String chave, Pattern padrao, String texto) {
        var resultado = padrao.matcher(texto);
        if (resultado.find()) copiar(campos, chave, resultado.group(1).trim());
    }

    private static void copiar(Map<String, String> campos, String chave, String valor) {
        if (valor != null && !valor.isBlank()) campos.put(chave, valor);
    }

    private static void encontrarValor(Map<String, String> campos, String chave, Pattern padrao, String texto) {
        var resultados = padrao.matcher(texto);
        String valor = null;
        while (resultados.find()) {
            String atual = resultados.group(1).replace(" ", "").replace("\u00a0", "");
            if (atual.contains(",")) atual = atual.replace(".", "").replace(',', '.');
            if (valor != null && new BigDecimal(valor).compareTo(new BigDecimal(atual)) != 0) return;
            if (valor == null) valor = atual;
        }
        copiar(campos, chave, valor);
    }

    public FaturaFiscal normalizar(FaturaFiscal fatura) {
        if (fatura == null) throw FaturaPedidoException.invalido("Preencha os dados fiscais.");
        String tipo = codigo(fatura.tipo());
        String pais = codigo(fatura.paisEmitente());
        String nif = contribuinte(fatura.nifEmitente());
        String numero = opcional(fatura.numero(), 120);
        String moeda = codigo(fatura.moeda());
        if (!TIPOS.contains(tipo) || !PAISES.contains(pais) || nif == null || numero == null
                || fatura.dataEmissao() == null || fatura.dataEmissao().getYear() < 1900
                || fatura.dataEmissao().isAfter(LocalDate.now(java.time.ZoneId.of("Europe/Lisbon")))
                || ("PT".equals(pais) && !nif.matches("\\d{9}"))) {
            throw FaturaPedidoException.invalido("Verifique o país, NIF do emitente, tipo, número e data de emissão.");
        }
        try {
            if (moeda.length() != 3 || Currency.getInstance(moeda).getDefaultFractionDigits() < 0) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException erro) {
            throw FaturaPedidoException.invalido("Indique uma moeda ISO válida.");
        }
        boolean credito = "NC".equals(tipo);
        BigDecimal total = monetario(fatura.total());
        BigDecimal iva = monetario(fatura.iva());
        if ((!credito && (total.signum() < 0 || iva.signum() < 0)) || iva.abs().compareTo(total.abs()) > 0) {
            throw FaturaPedidoException.invalido("Verifique o sinal e os montantes de total e IVA.");
        }
        iva = sinal(iva, credito);
        List<ParcelaIva> parcelas = fatura.parcelas() == null ? List.of() : fatura.parcelas();
        if (parcelas.size() > 32) throw FaturaPedidoException.invalido("O detalhe de IVA tem demasiadas parcelas.");
        var normalizadas = parcelas.stream().map(p -> parcela(p, credito)).toList();
        if (!normalizadas.isEmpty() && normalizadas.stream().map(ParcelaIva::imposto)
                .reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(iva) != 0) {
            throw FaturaPedidoException.invalido("O IVA das parcelas deve coincidir com o total de IVA.");
        }
        String atcud = opcional(codigo(fatura.atcud()), 70);
        if ("0".equals(atcud)) atcud = null;
        if (atcud != null && !atcud.matches("[A-Z0-9]+-[0-9]+")) throw FaturaPedidoException.invalido("Verifique o ATCUD.");
        if (numeroNormalizado(tipo, numero).isBlank()) throw FaturaPedidoException.invalido("Indique a série e o número do documento.");
        return new FaturaFiscal(pais, nif, opcional(fatura.nomeEmitente(), 200), contribuinte(fatura.nifAdquirente()),
                tipo, numero, atcud, fatura.dataEmissao(), moeda, sinal(total, credito), iva, normalizadas);
    }

    public static String numeroNormalizado(String tipo, String numero) {
        String chave = codigo(numero).replaceFirst("^" + tipo + "(\\h+|[-:])", "");
        return chave.replaceAll("\\s+", "");
    }

    private ParcelaIva parcela(ParcelaIva p, boolean credito) {
        if (p == null) throw FaturaPedidoException.invalido("Preencha o detalhe de IVA.");
        String regime = opcional(codigo(p.regime()), 24);
        BigDecimal taxa = p.taxa();
        if (regime == null || (taxa != null && (taxa.scale() > 4 || taxa.signum() < 0
                || taxa.compareTo(BigDecimal.valueOf(100)) > 0))) {
            throw FaturaPedidoException.invalido("Verifique a taxa e o regime de IVA.");
        }
        return new ParcelaIva(opcional(codigo(p.regiao()), 12), regime, taxa == null ? null : taxa.setScale(4),
                sinal(monetario(p.base()), credito), sinal(monetario(p.imposto()), credito));
    }

    private static BigDecimal sinal(BigDecimal valor, boolean credito) {
        return credito ? valor.abs().negate() : valor;
    }

    private static BigDecimal monetario(BigDecimal valor) {
        if (valor == null || valor.scale() > 4 || (long) valor.precision() - valor.scale() > 15) {
            throw FaturaPedidoException.invalido("Indique montantes válidos com até quatro casas decimais.");
        }
        return valor.setScale(4);
    }

    private static String contribuinte(String valor) {
        String nif = opcional(codigo(valor).replaceAll("[\\s.-]+", "").replaceFirst("^PT(?=\\d{9}$)", ""), 32);
        if (nif != null && !nif.matches("[A-Z0-9]+")) throw FaturaPedidoException.invalido("Verifique os identificadores fiscais.");
        return nif;
    }

    private static String codigo(String valor) {
        return valor == null ? "" : Normalizer.normalize(valor.trim(), Normalizer.Form.NFKC).toUpperCase(Locale.ROOT);
    }

    private static String opcional(String valor, int limite) {
        if (valor == null || valor.isBlank()) return null;
        String limpo = valor.strip();
        if (limpo.length() > limite || limpo.chars().anyMatch(Character::isISOControl)) {
            throw FaturaPedidoException.invalido("Um campo fiscal contém caracteres inválidos ou excede o limite.");
        }
        return limpo;
    }
}
