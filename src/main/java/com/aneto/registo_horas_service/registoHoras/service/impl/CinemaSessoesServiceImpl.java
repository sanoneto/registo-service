package com.aneto.registo_horas_service.registoHoras.service.impl;

import com.aneto.registo_horas_service.registoHoras.dto.response.SessaoCinemaDTO;
import com.aneto.registo_horas_service.registoHoras.service.CinemaSessoesService;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class CinemaSessoesServiceImpl implements CinemaSessoesService {

    private static final Pattern HORA_PATTERN = Pattern.compile("\\b([01]?\\d|2[0-3]):[0-5]\\d\\b");
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private record CacheEntry(List<SessaoCinemaDTO> sessoes, Instant expiresAt) {}

    private final Map<String, CacheEntry> localCache = new ConcurrentHashMap<>();

    @Override
    public List<SessaoCinemaDTO> buscarSessoesPorFilme(String titulo, String cidade) {
        if (titulo == null || titulo.isBlank()) {
            return Collections.emptyList();
        }

        String cacheKey = normalizarTexto(titulo);
        CacheEntry cached = localCache.get(cacheKey);
        List<SessaoCinemaDTO> todasSessoes;

        if (cached != null && Instant.now().isBefore(cached.expiresAt())) {
            todasSessoes = cached.sessoes();
        } else {
            todasSessoes = consultarFontesPortugal(titulo);
            if (!todasSessoes.isEmpty()) {
                localCache.put(cacheKey, new CacheEntry(todasSessoes, Instant.now().plus(6, ChronoUnit.HOURS)));
            }
        }

        if (cidade == null || cidade.isBlank()) {
            return todasSessoes;
        }

        String filtro = cidade.toLowerCase().trim();
        return todasSessoes.stream()
                .filter(s -> s.getCidade().toLowerCase().contains(filtro)
                        || s.getCinema().toLowerCase().contains(filtro))
                .toList();
    }

    private List<SessaoCinemaDTO> consultarFontesPortugal(String titulo) {
        // 1. Consulta direta aos Cinemas NOS (ex: /filmes/dune---duna-parte-tres)
        List<SessaoCinemaDTO> sessoes = buscarNosCinemasNOS(titulo);
        if (!sessoes.isEmpty()) {
            return sessoes;
        }

        // 2. Fallback via Filmspot
        sessoes = buscarNoFilmspot(titulo);
        if (!sessoes.isEmpty()) {
            return sessoes;
        }

        // 3. Fallback via SAPO Mag
        return buscarNoSapoMag(titulo);
    }

    private List<SessaoCinemaDTO> buscarNosCinemasNOS(String titulo) {
        try {
            // Na NOS, títulos como "Dune - Duna: Parte Três" geram "dune---duna-parte-tres"
            String slugNos = toNosSlug(titulo);
            String slugSimples = toSlug(titulo);

            List<String> urlsTentativa = List.of(
                    "https://www.cinemas.nos.pt/filmes/" + slugNos,
                    "https://www.cinemas.nos.pt/filmes/" + slugSimples
            );

            Document doc = null;
            for (String url : urlsTentativa) {
                Document candidate = Jsoup.connect(url)
                        .userAgent(USER_AGENT)
                        .header("Accept-Language", "pt-PT,pt;q=0.9")
                        .timeout(8000)
                        .ignoreHttpErrors(true)
                        .get();

                if (candidate.connection().response().statusCode() == 200
                        && candidate.text().contains("Cinemas NOS")) {
                    doc = candidate;
                    break;
                }
            }

            if (doc == null) {
                return Collections.emptyList();
            }

            List<SessaoCinemaDTO> sessoes = new ArrayList<>();
            // Procura blocos onde aparece "Cinemas NOS <Nome>" seguido de formato e horas
            Elements elementos = doc.select("div, section, article, li");
            for (Element el : elementos) {
                String ownText = el.ownText().trim();
                if (!ownText.startsWith("Cinemas NOS ")) {
                    continue;
                }

                String nomeCinema = ownText;
                Element container = el.parent();
                for (int i = 0; i < 3 && container != null; i++) {
                    if (HORA_PATTERN.matcher(container.text()).find()) {
                        break;
                    }
                    container = container.parent();
                }

                if (container == null) continue;

                String textoBloco = container.text();
                Matcher matcher = HORA_PATTERN.matcher(textoBloco);
                List<String> horarios = new ArrayList<>();
                while (matcher.find()) {
                    String hora = matcher.group();
                    if (!horarios.contains(hora)) {
                        horarios.add(hora);
                    }
                }

                if (horarios.isEmpty()) continue;

                boolean jaExiste = sessoes.stream()
                        .anyMatch(s -> s.getCinema().equalsIgnoreCase(nomeCinema));
                if (!jaExiste) {
                    sessoes.add(SessaoCinemaDTO.builder()
                            .cinema(nomeCinema)
                            .cidade(extrairCidade(nomeCinema))
                            .sala(detectarSala(textoBloco))
                            .horarios(horarios)
                            .build());
                }
            }

            return sessoes;
        } catch (Exception e) {
            log.warn("Cinemas NOS indisponível para '{}': {}", titulo, e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<SessaoCinemaDTO> buscarNoFilmspot(String titulo) {
        try {
            String slug = toSlug(titulo);
            Document filmeDoc = Jsoup.connect("https://filmspot.pt/filme/" + slug + "/")
                    .userAgent(USER_AGENT)
                    .header("Accept-Language", "pt-PT,pt;q=0.9")
                    .timeout(8000)
                    .ignoreHttpErrors(true)
                    .get();

            if (filmeDoc.connection().response().statusCode() != 200) {
                String queryUrl = "https://filmspot.pt/pesquisa/?q=" + URLEncoder.encode(titulo, StandardCharsets.UTF_8);
                Document searchDoc = Jsoup.connect(queryUrl)
                        .userAgent(USER_AGENT)
                        .header("Accept-Language", "pt-PT,pt;q=0.9")
                        .timeout(8000)
                        .ignoreHttpErrors(true)
                        .get();

                if (searchDoc.connection().response().statusCode() != 200) {
                    return Collections.emptyList();
                }

                Element firstMovieLink = searchDoc.selectFirst("a[href*=/filme/]");
                if (firstMovieLink == null) {
                    return Collections.emptyList();
                }

                String urlFilme = firstMovieLink.absUrl("href").isBlank()
                        ? "https://filmspot.pt" + firstMovieLink.attr("href")
                        : firstMovieLink.absUrl("href");

                filmeDoc = Jsoup.connect(urlFilme)
                        .userAgent(USER_AGENT)
                        .header("Accept-Language", "pt-PT,pt;q=0.9")
                        .timeout(8000)
                        .ignoreHttpErrors(true)
                        .get();

                if (filmeDoc.connection().response().statusCode() != 200) {
                    return Collections.emptyList();
                }
            }

            return extrairSessoesDeLinks(filmeDoc, "a[href*=/cinema/]");
        } catch (Exception e) {
            log.warn("Filmspot indisponível para '{}': {}", titulo, e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<SessaoCinemaDTO> buscarNoSapoMag(String titulo) {
        try {
            String queryUrl = "https://mag.sapo.pt/pesquisa?q=" + URLEncoder.encode(titulo, StandardCharsets.UTF_8);
            Document searchDoc = Jsoup.connect(queryUrl)
                    .userAgent(USER_AGENT)
                    .header("Accept-Language", "pt-PT,pt;q=0.9")
                    .timeout(8000)
                    .ignoreHttpErrors(true)
                    .get();

            if (searchDoc.connection().response().statusCode() != 200) {
                return Collections.emptyList();
            }

            Element linkFilme = searchDoc.selectFirst("a[href*=/cinema/filmes/]");
            if (linkFilme == null) {
                return Collections.emptyList();
            }

            String resolvedUrl = linkFilme.absUrl("href").isBlank()
                    ? "https://mag.sapo.pt" + linkFilme.attr("href")
                    : linkFilme.absUrl("href");

            Document filmeDoc = Jsoup.connect(resolvedUrl)
                    .userAgent(USER_AGENT)
                    .header("Accept-Language", "pt-PT,pt;q=0.9")
                    .timeout(8000)
                    .ignoreHttpErrors(true)
                    .get();

            if (filmeDoc.connection().response().statusCode() != 200) {
                return Collections.emptyList();
            }

            return extrairSessoesDeLinks(filmeDoc, "a[href*=/cinema/salas/]");
        } catch (Exception e) {
            log.warn("SAPO Mag indisponível para '{}': {}", titulo, e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<SessaoCinemaDTO> extrairSessoesDeLinks(Document doc, String cssLinkSelector) {
        List<SessaoCinemaDTO> sessoes = new ArrayList<>();
        Elements linksCinema = doc.select(cssLinkSelector);

        for (Element linkCinema : linksCinema) {
            String nomeCinema = linkCinema.text().trim();
            if (nomeCinema.isBlank()) continue;

            Element bloco = linkCinema.parent();
            for (int i = 0; i < 4 && bloco != null; i++) {
                if (HORA_PATTERN.matcher(bloco.text()).find()) {
                    break;
                }
                bloco = bloco.parent();
            }

            if (bloco == null) continue;

            String textoBloco = bloco.text();
            Matcher matcher = HORA_PATTERN.matcher(textoBloco);
            List<String> horarios = new ArrayList<>();
            while (matcher.find()) {
                String hora = matcher.group();
                if (!horarios.contains(hora)) {
                    horarios.add(hora);
                }
            }

            if (horarios.isEmpty()) continue;

            boolean jaAdicionado = sessoes.stream()
                    .anyMatch(s -> s.getCinema().equalsIgnoreCase(nomeCinema));

            if (!jaAdicionado) {
                sessoes.add(SessaoCinemaDTO.builder()
                        .cinema(nomeCinema)
                        .cidade(extrairCidade(nomeCinema + " " + textoBloco))
                        .sala(detectarSala(textoBloco))
                        .horarios(horarios)
                        .build());
            }
        }

        return sessoes;
    }

    private String detectarSala(String textoBloco) {
        String upper = textoBloco.toUpperCase();
        if (upper.contains("IMAX")) return "IMAX";
        if (upper.contains("4DX")) return "4DX";
        if (upper.contains("SCREENX")) return "ScreenX";
        if (upper.contains("3D")) return "3D";
        if (upper.contains("VIP")) return "VIP";
        return "2D";
    }

    private String normalizarTexto(String input) {
        return Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9\\s-]", "")
                .trim();
    }

    private String toNosSlug(String input) {
        String noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase();
        // Converte " - " em "---" como usado nos URLs dos Cinemas NOS
        String withTripleDash = noAccents.replaceAll("\\s+-\\s+", "---");
        return withTripleDash
                .replaceAll("[^a-z0-9\\s-]", "")
                .trim()
                .replaceAll("\\s+", "-");
    }

    @Override
    public String extrairTextoLimpo(Element parent, String cssQuery) {
        Element el = parent.selectFirst(cssQuery);
        return el != null ? el.text().trim() : "";
    }

    @Override
    public String extrairCidade(String nomeCinema) {
        String lower = nomeCinema.toLowerCase();
        if (lower.contains("vasco da gama") || lower.contains("colombo") || lower.contains("amoreiras")
                || lower.contains("el corte") || lower.contains("alvaláxia") || lower.contains("saldanha")
                || lower.contains("lisboa")) {
            return "Lisboa";
        }
        if (lower.contains("alegro") || lower.contains("loureshopping") || lower.contains("odivelas")
                || lower.contains("ubbo") || lower.contains("cascais") || lower.contains("oeiras")
                || lower.contains("almada") || lower.contains("montijo") || lower.contains("sintra")) {
            return "Grande Lisboa";
        }
        if (lower.contains("norteshopping") || lower.contains("arrábida") || lower.contains("mar shopping")
                || lower.contains("alameda") || lower.contains("gaia") || lower.contains("porto")
                || lower.contains("matosinhos")) {
            return "Porto";
        }
        return "Portugal";
    }

    @Override
    public String toSlug(String input) {
        return normalizarTexto(input).replaceAll("\\s+", "-");
    }
}