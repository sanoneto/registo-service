package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.config.FaturaLimites;
import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import com.aneto.registo_horas_service.faturas.dto.ImportacaoResponse;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.aneto.registo_horas_service.faturas.modelos.ImportacaoFatura.Estado.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(ArquivoFaturasPostgresIntegrationTest.Config.class)
@EnabledIfSystemProperty(named = "faturas.pg.port", matches = "[0-9]{2,5}")
class ArquivoFaturasPostgresIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ArquivoFaturasService arquivo;
    @Autowired Memoria r2;
    @Autowired LimpezaRascunhosFiscais limpeza;
    private static final AtomicInteger NIF = new AtomicInteger(200_000_000);

    @Test
    void sugereNomePorNifApenasDoHistoricoDaMesmaEmpresa() throws Exception {
        var dono = empresa();
        var externo = empresa();
        var original = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(0x112799))), null);
        var dados = dados("S/1", "TESTE-1");
        arquivo.confirmar(dono.empresa(), original.id(), dono.conta(), dados);

        var nova = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(0x229911))), DocumentosFiscaisTest.QR);
        assertTrue(nova.extracao().fontes().stream().anyMatch(fonte -> fonte.origem().equals("HISTORICO")
                && dados.nomeEmitente().equals(fonte.campos().get("nomeEmitente"))
                && dados.nifEmitente().equals(fonte.campos().get("nifEmitente"))));
        assertEquals(nova.extracao(), arquivo.consultar(dono.empresa(), nova.id(), dono.conta()).extracao());

        var noutra = arquivo.importar(externo.empresa(), externo.conta(), List.of(upload(ficheiro(0x991122))), DocumentosFiscaisTest.QR);
        assertTrue(noutra.extracao().fontes().stream().noneMatch(fonte -> fonte.origem().equals("HISTORICO")));
    }

    @Test
    void retomaFalhaParcialValidaShaEConfirmaAmbasAsPaginas() throws Exception {
        var dono = empresa();
        byte[] primeira = ficheiro(0x224466);
        byte[] segunda = ficheiro(0x773344);
        r2.falharHash = DocumentosFiscais.sha256(segunda);

        var importacao = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(primeira), upload(segunda)), null);
        assertEquals(ARQUIVO_INCOMPLETO, importacao.estado());
        assertEquals(List.of(true, false), importacao.documentos().stream().map(ImportacaoResponse.Documento::arquivado).toList());
        assertEquals(2, contar("faturas_documento", dono.empresa()));
        assertThrows(FaturaPedidoException.class, () -> arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/1", "TESTE-1")));

        r2.falharHash = null;
        assertThrows(FaturaPedidoException.class, () -> arquivo.retomar(dono.empresa(), importacao.id(), dono.conta(),
                List.of(upload(new byte[]{1, 2}))));
        var retomada = arquivo.retomar(dono.empresa(), importacao.id(), dono.conta(), List.of(upload(segunda)));
        assertEquals(EM_REVISAO, retomada.estado());
        assertEquals(2, r2.originais.keySet().stream().filter(k -> k.startsWith(dono.empresa() + "/")).count());

        String chave = jdbc.queryForObject("select chave from registos.faturas_documento where id = ?", String.class,
                importacao.documentos().getLast().id());
        r2.originais.put(chave, new byte[segunda.length]);
        assertThrows(DocumentStorageService.StorageException.class,
                () -> arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/1", "TESTE-1")));
        assertEquals(0, contar("faturas_fatura", dono.empresa()));
        r2.originais.put(chave, segunda);

        var confirmada = arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/1", "TESTE-1"));
        assertEquals(CONFIRMADA, confirmada.estado());
        assertEquals(confirmada.faturaId(),
                arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/1", "TESTE-1")).faturaId());
        assertThrows(FaturaPedidoException.class,
                () -> arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/2", "TESTE-2")));
        assertEquals(1, contar("faturas_iva", dono.empresa()));
        assertEquals(4, contar("faturas_auditoria", dono.empresa()));
        assertTrue(arquivo.download(dono.empresa(), importacao.id(), importacao.documentos().getFirst().id(), dono.conta())
                .toString().contains("X-Amz-Expires=120"));
    }

    @Test
    void impedeAcessoPorIdentificadoresExternosEDeduplicaApenasDentroDaEmpresa() throws Exception {
        var dono = empresa();
        var outro = empresa();
        byte[] original = ficheiro(0xccae11);
        var importacao = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(original)), null);
        var daOutra = arquivo.importar(outro.empresa(), outro.conta(), List.of(upload(original)), null);
        UUID idDoc = importacao.documentos().getFirst().id();
        assertThrows(AccessDeniedException.class, () -> arquivo.consultar(dono.empresa(), importacao.id(), outro.conta()));
        assertThrows(FaturaPedidoException.class, () -> arquivo.download(outro.empresa(), daOutra.id(), idDoc, outro.conta()));
        assertThrows(FaturaPedidoException.class, () -> arquivo.previsualizar(outro.empresa(), daOutra.id(), idDoc, outro.conta(), 0));

        assertEquals(CONFIRMADA, arquivo.confirmar(dono.empresa(), importacao.id(), dono.conta(), dados("S/1", "TESTE-1")).estado());
        assertEquals(CONFIRMADA, arquivo.confirmar(outro.empresa(), daOutra.id(), outro.conta(), dados("S/1", "TESTE-1")).estado());

        var repetida = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(original)), null);
        assertThrows(DataIntegrityViolationException.class,
                () -> arquivo.confirmar(dono.empresa(), repetida.id(), dono.conta(), dados("S/2", "TESTE-2")));
        var novoOriginal = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(0x443311))), null);
        assertThrows(DataIntegrityViolationException.class,
                () -> arquivo.confirmar(dono.empresa(), novoOriginal.id(), dono.conta(), dados("S/3", "TESTE-1")));
        assertThrows(DataIntegrityViolationException.class,
                () -> arquivo.confirmar(dono.empresa(), novoOriginal.id(), dono.conta(), dados("FT S / 1", "TESTE-7")));
        assertEquals(1, contar("faturas_fatura", dono.empresa()));
    }

    @Test
    void eliminaRascunhoMesmoSeOLimpezaFalharEProtegeFaturaConfirmada() throws Exception {
        var dono = empresa();
        var outro = empresa();
        var primeiro = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(23))), null);
        var confirmado = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(24))), null);
        arquivo.confirmar(dono.empresa(), confirmado.id(), dono.conta(), dados("S/1", "TESTE-1"));
        assertThrows(AccessDeniedException.class, () -> arquivo.eliminar(dono.empresa(), primeiro.id(), outro.conta()));
        assertThrows(FaturaPedidoException.class, () -> arquivo.eliminar(outro.empresa(), primeiro.id(), outro.conta()));
        assertThrows(FaturaPedidoException.class, () -> arquivo.eliminar(dono.empresa(), confirmado.id(), dono.conta()));
        var documento = primeiro.documentos().getFirst().id();
        String chave = chave(documento);
        r2.falharEliminacao = chave;
        try {
            arquivo.eliminar(dono.empresa(), primeiro.id(), dono.conta());
            arquivo.eliminar(dono.empresa(), primeiro.id(), dono.conta());
            assertEquals(List.of(confirmado.id()), arquivo.recentes(dono.empresa(), dono.conta()).stream()
                    .map(ImportacaoResponse::id).toList());
            assertThrows(FaturaPedidoException.class, () -> arquivo.consultar(dono.empresa(), primeiro.id(), dono.conta()));
            assertThrows(FaturaPedidoException.class, () -> arquivo.retomar(dono.empresa(), primeiro.id(), dono.conta(), List.of()));
            assertEquals(1, jdbc.queryForObject("select count(*) from registos.faturas_auditoria where importacao_id = ? and acao = 'ELIMINADA'",
                    Integer.class, primeiro.id()));
            limpeza.limpar();
            assertTrue(r2.originais.containsKey(chave));
        } finally {
            r2.falharEliminacao = null;
        }
        jdbc.update("update registos.faturas_documento set limpar_apos = now() where id = ?", documento);
        limpeza.limpar();
        assertFalse(r2.originais.containsKey(chave));
        assertTrue(r2.originais.containsKey(chave(confirmado.documentos().getFirst().id())));
    }

    @Test
    void substituiApenasUmaPaginaNaMesmaImportacaoERetemAntigaAtePutVerificado() throws Exception {
        var dono = empresa();
        var i = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(34)), upload(ficheiro(35))), DocumentosFiscaisTest.QR);
        UUID documento = i.documentos().getFirst().id();
        byte[] foto = ficheiro(36);
        r2.falharHash = DocumentosFiscais.sha256(foto);
        try {
            assertThrows(DocumentStorageService.StorageException.class,
                    () -> arquivo.substituir(dono.empresa(), i.id(), documento, dono.conta(), upload(foto), null));
            assertEquals(i.documentos(), arquivo.consultar(dono.empresa(), i.id(), dono.conta()).documentos());
            assertTrue(r2.originais.containsKey(chave(documento)));
        } finally {
            r2.falharHash = null;
        }
        var mudanca = arquivo.substituir(dono.empresa(), i.id(), documento, dono.conta(), upload(foto), null);
        assertEquals(i.id(), mudanca.id());
        assertEquals(i.documentos().getLast(), mudanca.documentos().getLast());
        assertNotEquals(documento, mudanca.documentos().getFirst().id());
        assertTrue(mudanca.extracao().fontes().isEmpty());
        assertArrayEquals(foto, r2.originais.get(chave(mudanca.documentos().getFirst().id())));
        assertThrows(FaturaPedidoException.class, () -> arquivo.previsualizar(dono.empresa(), i.id(), documento, dono.conta(), 0));
        limpeza.limpar();
        assertFalse(r2.originais.containsKey(chave(documento)));
    }

    private String chave(UUID documento) {
        return jdbc.queryForObject("select chave from registos.faturas_documento where id = ?", String.class, documento);
    }

    @Test
    void confirmaApenasUmaFaturaQuandoPedidosConcorrentesTemAMesmaIdentidade() throws Exception {
        var dono = empresa();
        var primeira = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(0x111111))), null);
        var segunda = arquivo.importar(dono.empresa(), dono.conta(), List.of(upload(ficheiro(0x222222))), null);
        var iniciar = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> confirmarDepois(dono, primeira, iniciar));
            var b = pool.submit(() -> confirmarDepois(dono, segunda, iniciar));
            iniciar.countDown();
            assertNotEquals(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
        assertEquals(1, contar("faturas_fatura", dono.empresa()));
    }

    private boolean confirmarDepois(Dono dono, ImportacaoResponse i, CountDownLatch iniciar) throws Exception {
        assertTrue(iniciar.await(5, TimeUnit.SECONDS));
        try {
            arquivo.confirmar(dono.empresa(), i.id(), dono.conta(), dados("S/1", "TESTE-1"));
            return true;
        } catch (DataIntegrityViolationException duplicado) {
            return false;
        }
    }

    private FaturaFiscal dados(String numero, String atcud) {
        return new FaturaFiscal("PT", "123456789", "Fornecedor sintético", null, "FT", numero, atcud,
                LocalDate.of(2022, 8, 2), "EUR", new BigDecimal("123.00"), new BigDecimal("23.00"),
                List.of(new FaturaFiscal.ParcelaIva("PT", "NORMAL", new BigDecimal("23"), new BigDecimal("100"), new BigDecimal("23.00"))));
    }

    private int contar(String tabela, UUID empresa) {
        return jdbc.queryForObject("select count(*) from registos." + tabela + " where empresa_id = ?", Integer.class, empresa);
    }

    private record Dono(UUID empresa, UUID conta) {}
    private Dono empresa() {
        var dono = new Dono(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("insert into registos.faturas_empresa(id, denominacao, nif) values (?, 'Fixture', ?)",
                dono.empresa(), String.valueOf(NIF.incrementAndGet()));
        jdbc.update("""
                insert into registos.faturas_membro(id, empresa_id, user_public_id, papel, ativo)
                values (?, ?, ?, 'PROPRIETARIO', true)
                """, UUID.randomUUID(), dono.empresa(), dono.conta());
        return dono;
    }

    private static MockMultipartFile upload(byte[] bytes) {
        return new MockMultipartFile("documentos", "ficheiro.png", "text/plain", bytes);
    }

    private static byte[] ficheiro(int cor) throws Exception {
        var imagem = new BufferedImage(24, 24, BufferedImage.TYPE_INT_RGB);
        imagem.setRGB(1, 1, cor);
        return DocumentosFiscaisTest.png(imagem);
    }

    @Configuration(proxyBeanMethods = false)
    @Import({EmpresaPostgresIntegrationTest.Config.class, ArquivoFaturasService.class,
            DocumentosFiscais.class, DadosFiscais.class, TesseractLocal.class, LimpezaRascunhosFiscais.class})
    static class Config {
        @Bean TransactionTemplate transactionTemplate(PlatformTransactionManager tx) { return new TransactionTemplate(tx); }
        @Bean Memoria r2() { return new Memoria(); }
        @Bean com.fasterxml.jackson.databind.ObjectMapper json() {
            return new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        }
        @Bean FaturaLimites limites() { return new FaturaLimites(1_000_000, 2_000_000, 4, 6, 1_000_000, 800,
                2, 1, 2, 8, 2, 384, "nao-existe-proact-test", "por"); }
    }

    static class Memoria implements DocumentStorageService {
        final Map<String, byte[]> originais = new ConcurrentHashMap<>();
        volatile String falharHash;
        volatile String falharEliminacao;

        public void guardar(String chave, String tipo, byte[] original) {
            if (DocumentosFiscais.sha256(original).equals(falharHash)) throw new StorageException("falha sintética");
            originais.putIfAbsent(chave, original.clone());
        }
        public Optional<byte[]> ler(String chave, int maxBytes) { return Optional.ofNullable(originais.get(chave)).map(byte[]::clone); }
        public void eliminarRascunho(String chave) {
            if (chave.equals(falharEliminacao)) throw new StorageException("falha sintética de eliminação");
            originais.remove(chave);
        }
        public URI assinarDownload(String chave) { return URI.create("https://arquivo.example.invalid/" + chave + "?X-Amz-Expires=120"); }
    }
}
