package com.aneto.registo_horas_service.registoHoras.service.impl;

import com.aneto.registo_horas_service.registoHoras.models.JogoTV;
import com.aneto.registo_horas_service.registoHoras.repository.JogoTVRepository;
import com.aneto.registo_horas_service.registoHoras.service.ProgramacaoTVService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ProgramacaoTVServiceImpl implements ProgramacaoTVService {

    private static final String ZAPPING_URL = "https://www.zerozero.pt/zapping.php";

    private final JogoTVRepository repository;

    public ProgramacaoTVServiceImpl(JogoTVRepository repository) {
        this.repository = repository;
    }

    @Scheduled(fixedRate = 7200000)
    public void updateJob() {
        log.info("Iniciando atualização da programação de TV...");

        List<JogoTV> novosJogos = extrairJogos();

        if (novosJogos != null && !novosJogos.isEmpty()) {
            repository.deleteAll();
            repository.saveAll(novosJogos);
            log.info("Base de dados atualizada com sucesso ({} jogos).", novosJogos.size());
        } else {
            log.error("Não foi possível obter novos dados. Mantendo os dados anteriores para evitar blackout.");
        }
    }

    @Override
    public List<JogoTV> extrairJogos() {
        List<JogoTV> listaJogos = new ArrayList<>();

        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(1000L, 3000L));

            Document doc = Jsoup.connect(ZAPPING_URL)
                    .userAgent(getRandomUserAgent())
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                    .header("Accept-Language", "pt-PT,pt;q=0.9,en-US;q=0.8,en;q=0.7")
                    .header("Referer", "https://www.zerozero.pt/")
                    .header("Upgrade-Insecure-Requests", "1")
                    .timeout(30000)
                    .followRedirects(true)
                    .get();

            return parseJogos(doc);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Atualização da programação de TV interrompida: {}", e.getMessage());
        } catch (IOException e) {
            log.error("Erro de conexão (Página não encontrada ou bloqueada): {}", e.getMessage());
        } catch (Exception e) {
            log.error("Erro inesperado no scraping: {}", e.getMessage());
        }
        return listaJogos;
    }

    List<JogoTV> parseJogos(Document doc) {
        List<JogoTV> jogos = new ArrayList<>();
        for (Element row : doc.select("table tr")) {
            String equipas = row.select("td.jogo").text();
            String hora = row.select("td.hora").text();
            Elements canais = row.select("td.canal");
            if (equipas.isBlank()) {
                Element home = row.selectFirst("td.home");
                Element away = row.selectFirst("td.away");
                if (home == null || away == null || home.text().isBlank() || away.text().isBlank()) continue;
                equipas = home.text() + " vs " + away.text();
                hora = row.children().stream().map(Element::text)
                        .filter(t -> t.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")).findFirst().orElse("");
                canais = row.select("td.away + td");
            }
            if (hora.isBlank() || canais.isEmpty()) continue;
            List<String> nomes = canais.select("img[alt]").eachAttr("alt");
            if (nomes.isEmpty()) nomes = List.of(canais.text());
            for (String nome : nomes.stream().map(String::strip).distinct().toList()) {
                String canal = nome.toUpperCase(java.util.Locale.ROOT);
                if (!isCanalDesejado(canal)) continue;
                JogoTV jogo = new JogoTV();
                jogo.setEquipas(equipas);
                jogo.setCanal(canal);
                jogo.setHora(hora);
                jogos.add(jogo);
            }
        }
        return jogos;
    }

    private boolean isCanalDesejado(String canal) {
        return canal.contains("SPORT TV")
                || canal.contains("BENFICA TV")
                || canal.contains("DAZN")
                || canal.contains("ELEVEN");
    }

    private String getRandomUserAgent() {
        String[] agents = {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0"
        };
        int idx = ThreadLocalRandom.current().nextInt(agents.length);
        return agents[idx];
    }
}