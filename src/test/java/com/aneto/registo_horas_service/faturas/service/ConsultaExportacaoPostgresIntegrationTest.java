package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.consulta.*;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import com.aneto.registo_horas_service.faturas.modelos.ExportacaoFaturas;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(ConsultaExportacaoPostgresIntegrationTest.Config.class)
@EnabledIfSystemProperty(named = "faturas.pg.port", matches = "[0-9]{2,5}")
class ConsultaExportacaoPostgresIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ConsultaFaturasService consulta;
    @Autowired ExportacoesService exportacoes;
    @Autowired GeradorRelatorios gerador;
    @Autowired Memoria r2;
    @Autowired LimitesExportacao limites;
    private static final AtomicInteger NIF = new AtomicInteger(300_000_000);
    private static final LocalDate FEVEREIRO = LocalDate.of(2024, 2, 1);
    private static final LocalDate BISSEXTO = LocalDate.of(2024, 2, 29);

    @Test
    void consultaBissextoAnoNovoPaginacaoEstadoPesquisaETotaisSemMisturarMoedas() {
        var empresa = empresa();
        var outra = empresa();
        var fevereiro = periodo(FEVEREIRO, BISSEXTO);
        fatura(outra, BISSEXTO, "FT", "DEMO/01", "EUR", "999", "99", "Serviços");
        fatura(empresa, LocalDate.of(2023, 12, 31), "FT", "ANO/23", "EUR", "11", "1", null);
        fatura(empresa, LocalDate.of(2024, 1, 1), "FT", "ANO/24", "EUR", "12", "2", null);
        var a = fatura(empresa, FEVEREIRO, "FT", "DEMO/01", "EUR", "123", "23", "Serviços");
        fatura(empresa, BISSEXTO, "NC", "DEMO/02", "EUR", "-12.30", "-2.30", "Serviços");
        fatura(empresa, BISSEXTO, "FT", "DEMO/03", "USD", "70", "0", null);
        fatura(empresa, BISSEXTO.plusDays(1), "FT", "DEMO/04", "EUR", "55", "5", null);

        var pagina = consulta.consultar(empresa.id(), empresa.ator(), fevereiro, 0, 1, OrdemFaturas.DATA_ASC);
        assertEquals(3L, pagina.pagina().total());
        assertEquals(a, pagina.pagina().faturas().getFirst().id());
        assertEquals(3, pagina.pagina().paginas());
        assertEquals(List.of("EUR", "USD"), pagina.totais().moedas().stream().map(FaturaConsultada.Total::moeda).toList());
        assertEquals(new BigDecimal("90.0000"), pagina.totais().moedas().getFirst().semIva());
        assertEquals(new BigDecimal("20.7000"), pagina.totais().moedas().getFirst().iva());
        assertEquals(new BigDecimal("110.7000"), pagina.totais().moedas().getFirst().comIva());
        assertEquals(new BigDecimal("20.7000"), pagina.totais().discriminacao().getFirst().parcela().imposto());
        var ano = consulta.consultar(empresa.id(), empresa.ator(), periodo(LocalDate.of(2023, 12, 31),
                LocalDate.of(2024, 1, 1)), 0, 20, OrdemFaturas.DATA_ASC);
        assertEquals(List.of("ANO/23", "ANO/24"), ano.pagina().faturas().stream().map(FaturaConsultada.Linha::numero).toList());

        var p = new FiltroFaturas(FEVEREIRO, BISSEXTO, "fornecedor", "123456789", "serviços", "FT",
                FiltroFaturas.Estado.CLASSIFICADA, "demo/01");
        assertEquals(a, consulta.consultar(empresa.id(), empresa.ator(), p, 0, 20, null).pagina().faturas().getFirst().id());
        var pesquisarPct = new FiltroFaturas(FEVEREIRO, BISSEXTO, null, null, null, null, null, "%");
        assertEquals(0, consulta.consultar(empresa.id(), empresa.ator(), pesquisarPct, 0, 20, null).pagina().total());
        var atcud = jdbc.queryForObject("select atcud from registos.faturas_fatura where id = ?", String.class, a);
        var procurarAtcud = new FiltroFaturas(FEVEREIRO, BISSEXTO, null, null, null, null, null, atcud);
        assertEquals(a, consulta.consultar(empresa.id(), empresa.ator(), procurarAtcud, 0, 1, null).pagina().faturas().getFirst().id());
        assertThrows(AccessDeniedException.class, () -> consulta.totais(empresa.id(), outra.ator(), fevereiro));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(FaturaPedidoException.class,
                () -> consulta.detalhe(outra.id(), outra.ator(), a)).getEstado());
    }

    @Test
    void geraLotePersistentePreservaSelecaoECategoriaEControlaDownload() throws Exception {
        var empresa = empresa();
        var outra = empresa();
        var a = fatura(empresa, BISSEXTO, "FT", "REL/01", "EUR", "123", "23", "Original");
        var b = fatura(empresa, BISSEXTO, "NC", "REL/02", "EUR", "-23", "-3", "Créditos");
        var externo = fatura(outra, BISSEXTO, "FT", "EXT/01", "EUR", "99", "9", "Outra");
        var filtro = periodo(FEVEREIRO, BISSEXTO);
        assertThrows(FaturaPedidoException.class, () -> exportacoes.criar(empresa.id(), empresa.ator(),
                new PedidoExportacao(FormatoExportacao.CSV, filtro, null, List.of(externo), null)));
        var pedido = exportacoes.criar(empresa.id(), empresa.ator(), new PedidoExportacao(FormatoExportacao.CSV, filtro,
                OrdemFaturas.NUMERO_ASC, List.of(a), new OpcoesCsv(OpcoesCsv.Separador.VIRGULA, OpcoesCsv.Decimal.PONTO, true, true)));
        assertEquals(1, pedido.faturas());
        assertEquals(ExportacaoFaturas.Estado.PENDENTE, pedido.estado());
        assertThrows(AccessDeniedException.class, () -> exportacoes.consultar(empresa.id(), pedido.id(), outra.ator()));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(FaturaPedidoException.class,
                () -> exportacoes.download(outra.id(), pedido.id(), outra.ator())).getEstado());

        consulta.classificar(empresa.id(), empresa.ator(), a, "Reclassificada");
        assertEquals("Reclassificada", consulta.detalhe(empresa.id(), empresa.ator(), a).fatura().categoria());
        var worker = new ProcessadorExportacoes(exportacoes, r2, gerador, limites);
        var outroWorker = new ProcessadorExportacoes(exportacoes, r2, gerador, limites);
        try {
            worker.processarFila();
            outroWorker.processarFila();
            long ate = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(12);
            while (exportacoes.consultar(empresa.id(), pedido.id(), empresa.ator()).estado() == ExportacaoFaturas.Estado.A_PROCESSAR
                    && System.nanoTime() < ate) Thread.sleep(30);
        } finally {
            worker.close();
            outroWorker.close();
        }
        assertEquals(ExportacaoFaturas.Estado.DISPONIVEL, exportacoes.consultar(empresa.id(), pedido.id(), empresa.ator()).estado());
        assertEquals(1, r2.escritas(empresa.id()));
        assertTrue(exportacoes.download(empresa.id(), pedido.id(), empresa.ator()).toString().contains("faturas-proact.csv"));
        String csv = r2.conteudo(empresa.id());
        assertTrue(csv.contains("\"Original\""));
        assertTrue(csv.contains("REL/01"));
        assertFalse(csv.contains("REL/02"));
        assertFalse(csv.contains("Reclassificada"));
        assertEquals(a, jdbc.queryForObject("select fatura_id from registos.faturas_exportacao_item where exportacao_id=?", UUID.class, pedido.id()));
        assertNotEquals(a, b);

        jdbc.update("update registos.faturas_exportacao set expira_em=now()-interval '1 second' where id=?", pedido.id());
        assertEquals(ExportacaoFaturas.Estado.EXPIRADA, exportacoes.consultar(empresa.id(), pedido.id(), empresa.ator()).estado());
        assertEquals(HttpStatus.GONE, assertThrows(FaturaPedidoException.class,
                () -> exportacoes.download(empresa.id(), pedido.id(), empresa.ator())).getEstado());
    }

    private FiltroFaturas periodo(LocalDate inicio, LocalDate fim) { return new FiltroFaturas(inicio, fim, null, null, null, null, null, null); }
    private record EmpresaTeste(UUID id, UUID ator) {}
    private EmpresaTeste empresa() {
        var alvo = new EmpresaTeste(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("insert into registos.faturas_empresa(id, denominacao, nif) values (?, 'Empresa sintética', ?)",
                alvo.id(), String.valueOf(NIF.incrementAndGet()));
        jdbc.update("""
                insert into registos.faturas_membro(id, empresa_id, user_public_id, papel, ativo)
                values (?, ?, ?, 'PROPRIETARIO', true)
                """, UUID.randomUUID(), alvo.id(), alvo.ator());
        return alvo;
    }

    private UUID fatura(EmpresaTeste e, LocalDate data, String tipo, String numero, String moeda, String total, String iva, String categoria) {
        UUID id = UUID.randomUUID();
        UUID importa = UUID.randomUUID();
        var bruto = new BigDecimal(total);
        var imposto = new BigDecimal(iva);
        jdbc.update("""
                insert into registos.faturas_importacao(id,empresa_id,autor,criada_em,estado,extracao)
                values (?,?,?,now(),'EM_REVISAO','{}')
                """, importa, e.id(), e.ator());
        jdbc.update("""
                insert into registos.faturas_fatura(id,empresa_id,importacao_id,autor,confirmada_em,pais_emitente,nif_emitente,
                nome_emitente,tipo,numero,numero_normalizado,atcud,data_emissao,moeda,total,iva,confirmacao_sha256,categoria)
                values (?,?,?,?,now(),'PT','123456789','Fornecedor Sintético',?,?,?,?,?,?,?, ?,repeat('a',64),?)
                """, id,e.id(),importa,e.ator(),tipo,numero,numero,"SINT-" + NIF.incrementAndGet(),data,moeda,bruto,imposto,categoria);
        jdbc.update("""
                update registos.faturas_importacao set estado='CONFIRMADA',fatura_id=? where empresa_id=? and id=?
                """, id,e.id(),importa);
        if (imposto.signum() != 0) jdbc.update("""
                insert into registos.faturas_iva(id,empresa_id,fatura_id,regiao,regime,taxa,base,imposto)
                values(?,?,?,'PT','NORMAL',23,?,?)
                """, UUID.randomUUID(),e.id(),id,bruto.subtract(imposto),imposto);
        return id;
    }

    @Configuration(proxyBeanMethods = false)
    @Import({EmpresaPostgresIntegrationTest.Config.class, ConsultaFaturasService.class, ConsultaFaturasRepository.class,
            ExportacoesService.class, GeradorRelatorios.class})
    static class Config {
        @Bean LimitesExportacao limites() { return new LimitesExportacao(true, 16, 8, 1, 3, 1, 2); }
        @Bean ObjectMapper json() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean Memoria memoria() { return new Memoria(); }
    }

    static class Memoria implements DocumentStorageService {
        final Map<String, byte[]> originais = new ConcurrentHashMap<>();
        final Map<String, byte[]> relatorios = new ConcurrentHashMap<>();
        long escritas(UUID empresa) { return relatorios.keySet().stream().filter(k -> k.startsWith("relatorios/" + empresa + "/")).count(); }
        String conteudo(UUID empresa) { return new String(relatorios.entrySet().stream().filter(e -> e.getKey().startsWith("relatorios/" + empresa + "/")).findFirst().orElseThrow().getValue(), StandardCharsets.UTF_8); }
        @Override public void guardar(String chave, String tipo, byte[] original) { originais.putIfAbsent(chave, original.clone()); }
        @Override public Optional<byte[]> ler(String chave, int tamanho) { return Optional.ofNullable(originais.get(chave)).map(byte[]::clone); }
        @Override public URI assinarDownload(String chave) { return URI.create("https://originais.example.invalid/" + chave); }
        @Override public void guardarRelatorio(String chave, String tipo, Path ficheiro) {
            try { relatorios.put(chave, Files.readAllBytes(ficheiro)); }
            catch (Exception erro) { throw new StorageException("Fixture indisponível"); }
        }
        @Override public URI assinarRelatorio(String chave, String nome, Duration maximo) {
            return URI.create("https://relatorios.example.invalid/" + chave + "?nome=" + nome);
        }
    }
}
