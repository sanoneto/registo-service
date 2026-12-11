package com.aneto.registo_horas_service.registoHoras.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CinemaNosService {
    private static final String NOS = "https://www.cinemas.nos.pt";
    private static final String DATA = "/graphql/execute.json/cinemas/";
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private final ObjectMapper objectMapper;

    public CinemaNosService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<Filme> cartaz() {
        List<Filme> filmes = new ArrayList<>();
        for (JsonNode movie : array(get(DATA + "getMoviesInTheaters").path("data").path("movieList"), "items")) {
            String id = movie.path("aggregateformatnumber").asText();
            String title = movie.path("title").asText();
            String url = movie.path("detailurl").asText();
            if (id.isBlank() || title.isBlank() || !url.startsWith("/filmes/")) continue;
            filmes.add(new Filme(id, title, NOS + url.replaceFirst("\\.html$", ""),
                    posterUrl(movie.path("portraitimages").path("path").asText())));
        }
        return filmes.stream().distinct().toList();
    }

    public Horarios horarios(UUID id) {
        JsonNode response = get("/bin/cinemas/render/getMovieSessions.getMovieSessionsAggregator.json?aggregateMovieId=" + id);
        return new Horarios(Instant.now(), parseSessions(response, enderecos()));
    }

    static List<Sessao> parseSessions(JsonNode response, Map<String, String> enderecos) {
        List<Sessao> sessoes = new ArrayList<>();
        for (JsonNode day : array(response, "days")) {
            for (JsonNode theater : array(day, "theaters")) {
                String cinema = theater.path("name").asText();
                String address = enderecos.getOrDefault(theater.path("theaterId").asText(), "");
                for (JsonNode session : array(theater, "sessions")) {
                    String date = session.path("operationalDate").asText().replaceFirst("Z$", "");
                    String time = session.path("time").asText();
                    try {
                        sessoes.add(new Sessao(cinema, address, LocalDate.parse(date), LocalTime.parse(time).toString(),
                                session.path("description").asText(), session.path("format").asText(),
                                session.path("version").asText()));
                    } catch (java.time.format.DateTimeParseException ex) {
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "A NOS devolveu uma sessão inválida", ex);
                    }
                }
            }
        }
        return sessoes.stream().distinct().sorted(Comparator.comparing(Sessao::data)
                .thenComparing(Sessao::cinema).thenComparing(Sessao::hora)).toList();
    }

    private Map<String, String> enderecos() {
        Map<String, String> addresses = new HashMap<>();
        try {
            for (JsonNode cinema : array(get(DATA + "getAllTheatersWithoutRegion").path("data").path("theaterList"), "items")) {
                addresses.put(cinema.path("uuid").asText(), cinema.path("address").path("plaintext").asText());
            }
        } catch (ResponseStatusException ex) {
            // O nome do cinema continua disponível no pedido de sessões.
        }
        return addresses;
    }

    private JsonNode get(String path) {
        try {
            var response = Jsoup.connect(NOS + path).timeout(6000)
                    .ignoreContentType(true).header("Accept", "application/json").execute();
            return objectMapper.readTree(decodeJson(response.bodyAsBytes()));
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Não foi possível consultar os Cinemas NOS", ex);
        }
    }

    static String decodeJson(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            // O serviço de horários da NOS pode enviar texto Windows-1252 com cabeçalho UTF-8.
            return new String(bytes, WINDOWS_1252);
        }
    }

    private static JsonNode array(JsonNode parent, String field) {
        JsonNode value = parent.path(field);
        if (!value.isArray()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inesperada dos Cinemas NOS");
        }
        return value;
    }

    private static String posterUrl(String path) {
        String absolute = path.startsWith("//") ? "https:" + path : path;
        if (absolute.startsWith("https://cdn.nos.pt/")) return URI.create(absolute).toASCIIString();
        return "";
    }

    public record Filme(String id, String titulo, String url, String cartaz) {}
    public record Sessao(String cinema, String morada, LocalDate data, String hora, String sala, String formato, String versao) {}
    public record Horarios(Instant atualizadoEm, List<Sessao> sessoes) {}
}
