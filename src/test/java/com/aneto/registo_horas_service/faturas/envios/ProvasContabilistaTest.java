package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ProvasContabilistaTest {
    private static final String CHAVE = "chave-de-teste-sem-acesso-real-0001";

    @Test
    void separaConviteVerificacaoCodigoESessao() {
        var provas = new ProvasContabilista(new EnviosProperties(false, "https://proact.example.invalid", CHAVE, CHAVE));
        UUID alvo = UUID.randomUUID();
        String convite = provas.token("convite", alvo);
        assertEquals(alvo, provas.seletor(convite));
        assertNotEquals(convite, provas.token("verificacao", alvo));
        assertNotEquals(provas.novaSessao(alvo), provas.novaSessao(alvo));
        assertTrue(provas.codigo(alvo).matches("[0-9]{8}"));
        assertTrue(provas.confere(provas.hash(convite), convite));
        assertFalse(provas.confere(provas.hash(convite), provas.token("verificacao", alvo)));
        assertTrue(provas.link("convite", convite).startsWith("https://proact.example.invalid/contabilista#convite="));
        assertThrows(FaturaPedidoException.class, () -> provas.exigirInterno("errada"));
        assertDoesNotThrow(() -> provas.exigirInterno(CHAVE));
        assertThrows(FaturaPedidoException.class, () -> provas.seletor("convite-invalido"));
        var postal = new ProvasContabilista(new EnviosProperties(false, "http://externo.invalid", CHAVE, CHAVE));
        assertThrows(FaturaPedidoException.class, () -> postal.link("convite", convite));
    }
}
