package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.consulta.ConsultaFaturasService;
import com.aneto.registo_horas_service.faturas.consulta.FiltroFaturas;
import com.aneto.registo_horas_service.faturas.envios.*;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import com.aneto.registo_horas_service.faturas.modelos.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.aneto.registo_horas_service.faturas.envios.CalendarioContabilistico.Periodicidade.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(EnvioContabilistaPostgresIntegrationTest.Config.class)
@EnabledIfSystemProperty(named = "faturas.pg.port", matches = "[0-9]{2,5}")
class EnvioContabilistaPostgresIntegrationTest {
    private static final AtomicInteger NIF = new AtomicInteger(610_000_000);
    private static final LocalDate FEVEREIRO = LocalDate.of(2024, 2, 1);
    private static final LocalDate FIM = LocalDate.of(2024, 2, 29);
    @Autowired JdbcTemplate jdbc;
    @Autowired ConfiguracaoContabilistaService config;
    @Autowired EnvioContabilistaService envios;
    @Autowired AcessoContabilistaService portal;
    @Autowired OutboxContabilistaService outbox;
    @Autowired ProvasContabilista provas;
    @Autowired ConsultaFaturasService consulta;
    @Autowired ExportacoesService exportacoes;
    @Autowired GeradorRelatorios gerador;
    @Autowired ConsultaExportacaoPostgresIntegrationTest.Memoria armazenamento;
    @Autowired LimitesExportacao limites;
    @Autowired ArquivoFaturasService arquivo;

    @Test
    void integraCapturaArquivoQuatroFormatosEnvioPrivadoERecuperacao() throws Exception {
        var empresa = empresa();
        var outra = empresa();
        byte[] foto = DocumentosFiscaisTest.png(new java.awt.image.BufferedImage(320, 320, java.awt.image.BufferedImage.TYPE_INT_RGB));
        byte[] pdf = DocumentosFiscaisTest.pdf(1, true, true);
        var importacao = arquivo.importar(empresa.id(), empresa.ator(), List.of(
                new org.springframework.mock.web.MockMultipartFile("documentos", "foto.png", "image/png", foto),
                new org.springframework.mock.web.MockMultipartFile("documentos", "fatura.pdf", "application/pdf", pdf)), null);
        assertEquals(ImportacaoFatura.Estado.EM_REVISAO, importacao.estado());
        assertTrue(importacao.extracao().fontes().stream().anyMatch(f -> f.origem().equals("QR")));
        assertTrue(importacao.extracao().fontes().stream().anyMatch(f -> f.origem().equals("PDF")));
        assertTrue(importacao.documentos().stream().allMatch(d -> d.arquivado()));
        var fiscal = new com.aneto.registo_horas_service.faturas.dto.FaturaFiscal("PT", "123456789",
                "Fornecedor sintético", null, "FT", "PILOTO/01", "PILOTO-1", FIM, "EUR",
                new java.math.BigDecimal("123.00"), new java.math.BigDecimal("23.00"),
                List.of(new com.aneto.registo_horas_service.faturas.dto.FaturaFiscal.ParcelaIva("PT", "NORMAL",
                        new java.math.BigDecimal("23"), new java.math.BigDecimal("100"), new java.math.BigDecimal("23"))));
        var confirmada = arquivo.confirmar(empresa.id(), importacao.id(), empresa.ator(), fiscal);
        assertEquals(ImportacaoFatura.Estado.CONFIRMADA, confirmada.estado());
        var mes = filtro(FEVEREIRO, FIM);
        var trimestre = filtro(FEVEREIRO.minusMonths(1), LocalDate.of(2024, 3, 31));
        assertEquals(consulta.totais(empresa.id(), empresa.ator(), mes), consulta.totais(empresa.id(), empresa.ator(), trimestre));
        assertThrows(AccessDeniedException.class, () -> consulta.totais(empresa.id(), outra.ator(), mes));

        UUID contabilista = verificar(empresa, "piloto@example.invalid");
        var formatos = List.of(FormatoExportacao.values());
        var pedido = new EnvioContabilistaService.Pedido(mes, List.of(confirmada.faturaId()), List.of(contabilista), formatos, false, null);
        var resumo = envios.antever(empresa.id(), empresa.ator(), pedido);
        var envio = envios.enviar(empresa.id(), empresa.ator(), new EnvioContabilistaService.Pedido(
                mes, pedido.faturas(), pedido.destinatarios(), formatos, false, resumo.confirmacao()));
        var ids = jdbc.queryForList("select id from registos.faturas_exportacao where empresa_id=?", UUID.class, empresa.id());
        assertEquals(4, ids.size());
        for (UUID id : ids) preparar(empresa, id);
        var convite = convite(empresa, envio.id(), contabilista);
        var mensagem = outbox.reclamar(emailConvite(convite), Instant.now()).orElseThrow();
        assertTrue(mensagem.texto().contains("Ficheiros originais: 2"));
        assertTrue(outbox.reclamar(mensagem.id(), Instant.now()).isEmpty());
        String token = fragmento(mensagem.ligacao());
        portal.pedirCodigo(token);
        var sessao = portal.confirmarCodigo(token, provas.codigo(desafio(convite))).token();
        var lote = portal.lote(sessao);
        assertEquals(Set.copyOf(formatos), Set.copyOf(lote.formatos()));
        assertEquals(2, lote.originais().size());
        for (FormatoExportacao formato : formatos) assertNotNull(portal.relatorio(sessao, formato));
        byte[] zip = armazenamento.relatorios.entrySet().stream().filter(x -> x.getKey().startsWith("relatorios/" + empresa.id() + "/"))
                .filter(x -> x.getKey().endsWith(".zip")).findFirst().orElseThrow().getValue();
        var entradas = new HashMap<String, byte[]>();
        try (var stream = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (var entrada = stream.getNextEntry(); entrada != null; entrada = stream.getNextEntry()) {
                entradas.put(entrada.getName(), stream.readAllBytes());
            }
        }
        assertTrue(entradas.keySet().containsAll(List.of("relatorios/faturas.xlsx", "relatorios/faturas.csv", "relatorios/faturas.pdf")));
        var originaisZip = entradas.entrySet().stream().filter(x -> x.getKey().startsWith("originais/"))
                .map(x -> DocumentosFiscais.sha256(x.getValue())).collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of(DocumentosFiscais.sha256(foto), DocumentosFiscais.sha256(pdf)), originaisZip);

        var doc = lote.originais().getFirst().id();
        String chave = jdbc.queryForObject("select chave from registos.faturas_documento where id=?", String.class, doc);
        byte[] copia = armazenamento.originais.get(chave).clone();
        armazenamento.originais.put(chave, new byte[copia.length]);
        assertThrows(com.aneto.registo_horas_service.faturas.storage.DocumentStorageService.StorageException.class,
                () -> portal.original(sessao, doc));
        armazenamento.originais.put(chave, copia);
        assertEquals("originais.example.invalid", portal.original(sessao, doc).getHost());
        envios.revogar(empresa.id(), empresa.ator(), envio.id());
        assertThrows(FaturaPedidoException.class, () -> portal.original(sessao, doc));
    }

    @Test
    void enviaManualReutilizaCsvEProtegePortalPorDestinatarioEPorEmpresa() throws Exception {
        var empresa = empresa();
        var outra = empresa();
        var destino = verificar(empresa, "contas@example.invalid");
        var segundo = verificar(empresa, "segundo@example.invalid");
        var externo = verificar(outra, "contas@example.invalid");
        var fatura = fatura(empresa, FIM);
        var alheia = fatura(outra, FIM);
        var relatorio = exportacoes.criar(empresa.id(), empresa.ator(), new PedidoExportacao(
                FormatoExportacao.CSV, filtro(FEVEREIRO, FIM), null, List.of(fatura), null));
        assertThrows(AccessDeniedException.class, () -> envios.historico(empresa.id(), outra.ator(), 0));
        assertThrows(FaturaPedidoException.class, () -> envios.antever(empresa.id(), empresa.ator(), pedido(alheia, List.of(destino), null, false)));
        assertThrows(FaturaPedidoException.class, () -> envios.antever(empresa.id(), empresa.ator(), pedido(fatura, List.of(externo), null, false)));

        var destinatarios = List.of(destino, segundo);
        var resumo = envios.antever(empresa.id(), empresa.ator(), pedido(fatura, destinatarios, null, false));
        assertTrue(resumo.faturas().getFirst().aposFecho());
        assertEquals(EnvioContabilistaService.Disponibilidade.PENDENTE, resumo.faturas().getFirst().estado());
        var envio = envios.enviar(empresa.id(), empresa.ator(), pedido(fatura, destinatarios, resumo.confirmacao(), false));
        assertEquals(1, jdbc.queryForObject("select count(*) from registos.faturas_exportacao where empresa_id=?", Integer.class, empresa.id()));
        assertEquals(HttpStatus.CONFLICT, assertThrows(FaturaPedidoException.class, () ->
                envios.enviar(empresa.id(), empresa.ator(), pedido(fatura, destinatarios, resumo.confirmacao(), false))).getEstado());
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                insert into registos.faturas_envio_item(id,empresa_id,envio_id,fatura_id,revisao,apos_fecho)
                values (?,?,?,?,repeat('a',64),false)
                """, UUID.randomUUID(), empresa.id(), envio.id(), alheia));

        preparar(empresa, relatorio.id());
        var convite = convite(empresa, envio.id(), destino);
        var outroConvite = convite(empresa, envio.id(), segundo);
        var mensagem = outbox.reclamar(emailConvite(convite), Instant.now()).orElseThrow();
        assertTrue(mensagem.texto().contains("IVA documentado"));
        assertTrue(mensagem.texto().contains("EUR"));
        String token = fragmento(mensagem.ligacao());
        assertNotEquals(token, jdbc.queryForObject("select token_hash from registos.faturas_envio_convite where id=?", String.class, convite));
        assertEquals(token, fragmento(envios.ligacaoPartilha(empresa.id(), empresa.ator(), envio.id(), convite)));
        assertThrows(AccessDeniedException.class, () -> envios.ligacaoPartilha(empresa.id(), outra.ator(), envio.id(), convite));
        assertFalse(outbox.reclamar(mensagem.id(), Instant.now()).isPresent());
        var agora = Instant.now();
        outbox.evento(new OutboxContabilistaService.Evento("svix-1-" + envio.id(), "resend-" + envio.id(),
                mensagem.id(), "contas@example.invalid", "email.sent", agora), agora);
        assertEquals(EnvioOutbox.Estado.ACEITE, entrega(empresa, envio.id(), convite).entrega());
        var evento = new OutboxContabilistaService.Evento("svix-2-" + envio.id(), "resend-" + envio.id(),
                mensagem.id(), "contas@example.invalid", "email.delivered", agora.plusMillis(1));
        outbox.evento(evento, agora);
        outbox.evento(evento, agora);
        assertEquals(EnvioOutbox.Estado.ENTREGUE, entrega(empresa, envio.id(), convite).entrega());

        portal.pedirCodigo(token);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, assertThrows(FaturaPedidoException.class, () -> portal.pedirCodigo(token)).getEstado());
        String codigo = provas.codigo(desafio(convite));
        String outroToken = provas.token("convite", outroConvite);
        assertThrows(FaturaPedidoException.class, () -> portal.confirmarCodigo(outroToken, codigo));
        String sessao = portal.confirmarCodigo(token, codigo).token();
        assertThrows(FaturaPedidoException.class, () -> portal.confirmarCodigo(token, codigo));
        assertThrows(FaturaPedidoException.class, () -> portal.lote(token));
        assertEquals(1, portal.lote(sessao).faturas());
        assertTrue(portal.relatorio(sessao, FormatoExportacao.CSV).getHost().endsWith("example.invalid"));
        assertThrows(FaturaPedidoException.class, () -> portal.relatorio(sessao, FormatoExportacao.XLSX));
        assertThrows(FaturaPedidoException.class, () -> portal.original(sessao, alheia));
        assertNotNull(entrega(empresa, envio.id(), convite).primeiroAcesso());
        assertNotNull(entrega(empresa, envio.id(), convite).ultimoDownload());

        assertEquals(EnvioContabilistaService.Disponibilidade.JA_ENVIADA,
                envios.antever(empresa.id(), empresa.ator(), pedido(fatura, List.of(destino), null, false)).faturas().getFirst().estado());
        consulta.classificar(empresa.id(), empresa.ator(), fatura, "Categoria revista");
        var atualizado = envios.antever(empresa.id(), empresa.ator(), pedido(fatura, List.of(destino), null, true));
        assertEquals(EnvioContabilistaService.Disponibilidade.CORRIGIDA, atualizado.faturas().getFirst().estado());
        assertEquals("COMPLEMENTAR", envios.enviar(empresa.id(), empresa.ator(), pedido(fatura, List.of(destino), atualizado.confirmacao(), true)).tipo());
        envios.revogar(empresa.id(), empresa.ator(), envio.id());
        assertThrows(FaturaPedidoException.class, () -> envios.ligacaoPartilha(empresa.id(), empresa.ator(), envio.id(), convite));
        assertThrows(FaturaPedidoException.class, () -> portal.lote(sessao));
        assertTrue(outbox.reclamar(emailConvite(outroConvite), Instant.now()).isEmpty());
        assertEquals(envio.id(), envios.reenviar(empresa.id(), empresa.ator(), envio.id()).reenvioDe());
    }

    @Test
    void agendaPeriodosFechadosUmaVezMesmoComReplicasEValidaAprovacao() throws Exception {
        var empresa = empresa();
        assertFalse(config.consultar(empresa.id(), empresa.ator(), 0).preferencias().automatico());
        verificar(empresa, "automatico@example.invalid");
        fatura(empresa, FIM);
        Instant marco = Instant.parse("2024-03-01T10:00:00Z");
        config.configurar(empresa.id(), empresa.ator(), preferencias(MENSAL, true));
        envios.planear(empresa.id(), marco);
        assertTrue(envios.historico(empresa.id(), empresa.ator(), 0).isEmpty());
        try (var concorrentes = Executors.newFixedThreadPool(2)) {
            var a = concorrentes.submit(() -> envios.planear(empresa.id(), marco.plus(5, java.time.temporal.ChronoUnit.DAYS)));
            var b = concorrentes.submit(() -> envios.planear(empresa.id(), marco.plus(5, java.time.temporal.ChronoUnit.DAYS)));
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
        }
        var historico = envios.historico(empresa.id(), empresa.ator(), 0);
        assertEquals(1, historico.size());
        var mensal = historico.getFirst();
        assertEquals(EnvioContabilista.Estado.AGUARDA_APROVACAO, mensal.estado());
        assertEquals(FIM, mensal.fim());
        assertEquals(EnvioContabilista.Estado.PREPARACAO, envios.aprovar(empresa.id(), empresa.ator(), mensal.id()).estado());

        for (var frequencia : List.of(TRIMESTRAL, ANUAL)) {
            var outra = empresa();
            verificar(outra, "agendado@example.invalid");
            fatura(outra, FIM);
            config.configurar(outra.id(), outra.ator(), preferencias(frequencia, false));
            var instante = frequencia == TRIMESTRAL ? Instant.parse("2024-04-08T12:00:00Z") : Instant.parse("2025-01-08T12:00:00Z");
            envios.planear(outra.id(), instante);
            var agendado = envios.historico(outra.id(), outra.ator(), 0).getFirst();
            assertEquals(EnvioContabilista.Estado.PREPARACAO, agendado.estado());
            assertEquals(LocalDate.of(2024, 1, 1), agendado.inicio());
            assertEquals(frequencia == TRIMESTRAL ? LocalDate.of(2024, 3, 31) : LocalDate.of(2024, 12, 31), agendado.fim());
        }
    }

    @Test
    void limitaCodigoExpiraConviteEDistingueAtrasoDeResultadoIncerto() throws Exception {
        var empresa = empresa();
        var id = verificar(empresa, "falhas@example.invalid");
        var fatura = fatura(empresa, FIM);
        var r = envios.antever(empresa.id(), empresa.ator(), pedido(fatura, List.of(id), null, false));
        var envio = envios.enviar(empresa.id(), empresa.ator(), pedido(fatura, List.of(id), r.confirmacao(), false));
        UUID relatorio = jdbc.queryForObject("select id from registos.faturas_exportacao where empresa_id=?", UUID.class, empresa.id());
        preparar(empresa, relatorio);
        var convite = convite(empresa, envio.id(), id);
        var idEmail = emailConvite(convite);
        var agora = Instant.now();
        var m = outbox.reclamar(idEmail, agora).orElseThrow();
        outbox.resultado(idEmail, new OutboxContabilistaService.Resultado(m.reserva(), "ADIAR", null), agora);
        assertTrue(outbox.reclamar(idEmail, agora.plusSeconds(5)).isEmpty());
        assertFalse(outbox.reservarPublicacoes(agora.plusSeconds(5)).contains(idEmail));
        var deNovo = outbox.reclamar(idEmail, agora.plusSeconds(61)).orElseThrow();
        assertNotEquals(m.reserva(), deNovo.reserva());
        outbox.reservarPublicacoes(agora.plusSeconds(300));
        assertEquals(EnvioOutbox.Estado.INCERTO, entrega(empresa, envio.id(), convite).entrega());
        assertTrue(outbox.reclamar(idEmail, agora.plusSeconds(300)).isEmpty());
        assertThrows(FaturaPedidoException.class, () -> envios.reenviar(empresa.id(), empresa.ator(), envio.id()));
        outbox.reconciliar(empresa.id(), envio.id(), convite, empresa.ator(),
                new OutboxContabilistaService.Reconciliacao(false, null, "Confirmado na consola de teste"));
        assertEquals(EnvioOutbox.Estado.FALHA, entrega(empresa, envio.id(), convite).entrega());

        String token = fragmento(m.ligacao());
        portal.pedirCodigo(token);
        String codigo = provas.codigo(desafio(convite));
        String errado = codigo.equals("00000000") ? "00000001" : "00000000";
        for (int i = 0; i < 5; i++) assertEquals(HttpStatus.UNAUTHORIZED,
                assertThrows(FaturaPedidoException.class, () -> portal.confirmarCodigo(token, errado)).getEstado());
        assertEquals(HttpStatus.TOO_MANY_REQUESTS,
                assertThrows(FaturaPedidoException.class, () -> portal.confirmarCodigo(token, codigo)).getEstado());
        jdbc.update("update registos.faturas_envio_convite set expira_em=now()-interval '5 seconds' where id=?", convite);
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(FaturaPedidoException.class, () -> portal.pedirCodigo(token)).getEstado());
    }

    private void preparar(Empresa e, UUID exportacao) throws InterruptedException {
        try (var worker = new ProcessadorExportacoes(exportacoes, armazenamento, gerador, limites)) {
            long fim = System.nanoTime() + TimeUnit.SECONDS.toNanos(16);
            while (System.nanoTime() < fim && exportacoes.consultar(e.id(), exportacao, e.ator()).estado() != ExportacaoFaturas.Estado.DISPONIVEL) {
                worker.processarFila();
                Thread.sleep(30);
            }
        }
        assertEquals(ExportacaoFaturas.Estado.DISPONIVEL, exportacoes.consultar(e.id(), exportacao, e.ator()).estado());
        envios.prepararFila(Instant.now());
    }

    private ConfiguracaoContabilistaService.Preferencias preferencias(CalendarioContabilistico.Periodicidade p, boolean aprovar) {
        return new ConfiguracaoContabilistaService.Preferencias(p, 5, List.of(FormatoExportacao.CSV), aprovar, true);
    }

    private record Empresa(UUID id, UUID ator) {}
    private Empresa empresa() {
        var e = new Empresa(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("insert into registos.faturas_empresa(id,denominacao,nif) values (?, 'Empresa sintética', ?)", e.id(), String.valueOf(NIF.incrementAndGet()));
        jdbc.update("insert into registos.faturas_membro(id,empresa_id,user_public_id,papel,ativo) values (?,?,?,'PROPRIETARIO',true)",
                UUID.randomUUID(), e.id(), e.ator());
        return e;
    }
    private UUID fatura(Empresa e, LocalDate data) {
        UUID id = UUID.randomUUID();
        UUID importacao = UUID.randomUUID();
        String num = "SINT/" + NIF.incrementAndGet();
        jdbc.update("insert into registos.faturas_importacao(id,empresa_id,autor,criada_em,estado,extracao) values (?,?,?,now(),'EM_REVISAO','{}')",
                importacao, e.id(), e.ator());
        jdbc.update("""
                insert into registos.faturas_fatura(id,empresa_id,importacao_id,autor,confirmada_em,pais_emitente,nif_emitente,
                nome_emitente,tipo,numero,numero_normalizado,data_emissao,moeda,total,iva,confirmacao_sha256)
                values (?,?,?,?,now(),'PT','123456789','Fornecedor Sintético','FT',?, ?,?,'EUR',123,23,repeat('a',64))
                """, id, e.id(), importacao, e.ator(), num, num, data);
        jdbc.update("update registos.faturas_importacao set estado='CONFIRMADA',fatura_id=? where empresa_id=? and id=?", id, e.id(), importacao);
        return id;
    }

    private UUID verificar(Empresa e, String email) {
        var d = config.adicionar(e.id(), e.ator(), new ConfiguracaoContabilistaService.NovoDestinatario("Contabilista de teste", email));
        UUID m = jdbc.queryForObject("select verificacao_id from registos.faturas_envio_destinatario where id=?", UUID.class, d.id());
        var envelope = outbox.reclamar(m, Instant.now()).orElseThrow();
        config.confirmarDestinatario(fragmento(envelope.ligacao()));
        assertTrue(config.verificados(e.id(), e.ator()).stream().anyMatch(x -> x.id().equals(d.id())));
        return d.id();
    }
    private static String fragmento(String url) { return java.net.URI.create(url).getFragment().split("=", 2)[1]; }
    private UUID convite(Empresa empresa, UUID envio, UUID destino) {
        return jdbc.queryForObject("select id from registos.faturas_envio_convite where empresa_id=? and envio_id=? and destinatario_id=?",
                UUID.class, empresa.id(), envio, destino);
    }
    private UUID emailConvite(UUID id) {
        return jdbc.queryForObject("select entrega_id from registos.faturas_envio_convite where id=?", UUID.class, id);
    }
    private UUID desafio(UUID id) {
        return jdbc.queryForObject("select desafio_id from registos.faturas_envio_convite where id=?", UUID.class, id);
    }
    private EnvioContabilistaService.Entrega entrega(Empresa empresa, UUID envio, UUID convite) {
        return envios.historico(empresa.id(), empresa.ator(), 0).stream().filter(x -> x.id().equals(envio)).findFirst().orElseThrow().destinatarios()
                .stream().filter(x -> x.convite().equals(convite)).findFirst().orElseThrow();
    }
    private static FiltroFaturas filtro(LocalDate inicio, LocalDate fim) { return new FiltroFaturas(inicio, fim, null, null, null, null, null, null); }
    private static EnvioContabilistaService.Pedido pedido(UUID fatura, List<UUID> d, String confirmacao, boolean complementar) {
        return new EnvioContabilistaService.Pedido(filtro(FEVEREIRO, FIM), List.of(fatura), d, List.of(FormatoExportacao.CSV), complementar, confirmacao);
    }

    @Configuration(proxyBeanMethods = false)
    @Import({ConsultaExportacaoPostgresIntegrationTest.Config.class, ArquivoFaturasService.class,
            DocumentosFiscais.class, DadosFiscais.class, TesseractLocal.class})
    @ComponentScan(basePackageClasses = EnviosProperties.class,
            excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*(Controller|Handler)$"))
    static class Config {
        @Bean org.springframework.transaction.support.TransactionTemplate transacao(org.springframework.transaction.PlatformTransactionManager tx) {
            return new org.springframework.transaction.support.TransactionTemplate(tx);
        }
        @Bean com.aneto.registo_horas_service.faturas.config.FaturaLimites limitesArquivo() {
            return new com.aneto.registo_horas_service.faturas.config.FaturaLimites(1_000_000, 2_000_000, 4, 6, 1_000_000, 1800,
                    2, 1, 2, 8, 2, 384, "nao-existe-proact-test", "por");
        }
        @Bean EnviosProperties enviosProperties() {
            return new EnviosProperties(false, "https://portal.example.invalid", "chave-teste-provas-000000000000000",
                    "chave-teste-interna-000000000000000");
        }
    }
}
