package com.aneto.registo_horas_service.registoHoras.service.impl;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgramacaoTVServiceImplTest {
    private final ProgramacaoTVServiceImpl service = new ProgramacaoTVServiceImpl(null);

    @Test void currentAndLegacyRows() {
        var jogos = service.parseJogos(Jsoup.parse("""
            <table><tr><td>12:30</td><td class=home>A</td><td>vs</td><td class=away>B</td>
              <td><img alt="DAZN 1"><img alt="Outro"></td></tr>
            <tr><td class=hora>14:00</td><td class=jogo>C vs D</td><td class=canal>Sport TV 2</td></tr></table>
            """));
        assertEquals(2,jogos.size());
        assertEquals("A vs B",jogos.getFirst().getEquipas());
        assertEquals("12:30",jogos.getFirst().getHora());
        assertEquals("SPORT TV 2",jogos.getLast().getCanal());
    }

    @Test void incompleteSchedulePreservesCache() {
        assertTrue(service.parseJogos(Jsoup.parse("<table><tr><td class=home>A</td><td class=away>B</td><td>DAZN</td></tr></table>")).isEmpty());
    }
}
