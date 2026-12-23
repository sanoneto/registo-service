package com.aneto.registo_horas_service.registoHoras.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verify;

import com.aneto.registo_horas_service.registoHoras.controller.OrcamentoMensalController;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import com.aneto.registo_horas_service.registoHoras.repository.OrcamentoMensalRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.web.server.ResponseStatusException;

class OrcamentoMensalFaturasPersistenceTest {

    @Test
    void guardaCorrigeEEliminaFaturaApenasNoOrcamentoDoUtilizadorEPeriodo() {
        String utilizador = UUID.randomUUID().toString();
        String outroUtilizador = UUID.randomUUID().toString();
        String periodo = "2026-03";
        Map<String, Object> fatura = Map.of(
                "id", "qr-1", "name", "Estabelecimento", "date", "2026-03-05",
                "amount", new BigDecimal("12.34"), "invoiceCategory", "groceries");
        Map<String, Object> corrigida = Map.of(
                "id", "qr-1", "name", "Estabelecimento", "date", "2026-03-05",
                "amount", new BigDecimal("24.50"), "invoiceCategory", "shopping");

        try (var sessions = new Configuration()
                .addAnnotatedClass(OrcamentoMensalEntity.class)
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:faturas;MODE=PostgreSQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory()) {
            sessions.inTransaction(session -> {
                var service = service(session);
                service.upsertPorMes(utilizador, periodo, snapshot("01", List.of(fatura)));
                service.upsertPorMes(outroUtilizador, periodo, snapshot("01", List.of(fatura)));
            });
            sessions.inTransaction(session -> {
                var service = service(session);
                assertThat(faturas(service, utilizador, periodo)).hasSize(1);
                assertThat(faturas(service, utilizador, periodo).getFirst()).containsEntry("invoiceCategory", "groceries");
                assertThat(service.obterPorMes(utilizador, "2026-04")).isEmpty();
                assertThat(service.obterPorMes(utilizador, "2025-03")).isEmpty();
                service.upsertPorMes(utilizador, periodo, snapshot("02", List.of(corrigida)));
            });
            sessions.inTransaction(session -> {
                var service = service(session);
                assertThat(faturas(service, utilizador, periodo)).hasSize(1);
                var guardada = faturas(service, utilizador, periodo).getFirst();
                assertThat(guardada).containsEntry("invoiceCategory", "shopping");
                assertThat(new BigDecimal(guardada.get("amount").toString())).isEqualByComparingTo("24.50");
                service.upsertPorMes(utilizador, periodo, snapshot("03", List.of()));
            });
            sessions.inTransaction(session -> {
                var service = service(session);
                assertThat(faturas(service, utilizador, periodo)).isEmpty();
                assertThat(faturas(service, outroUtilizador, periodo)).hasSize(1);
                assertThat(faturas(service, outroUtilizador, periodo).getFirst()).containsEntry("invoiceCategory", "groceries");
            });
        }
    }

    @Test
    void rejeitaFaturaDuplicadaEntreCategoriasAntesDeGravar() {
        var repository = mock(OrcamentoMensalRepository.class);
        var service = new OrcamentoMensalService(repository);
        var utilizador = UUID.randomUUID();
        var chave = "[\"123456789\",\"G\",\"FS A/1\"]";
        Map<String, Object> fatura = Map.of("id", "qr-1", "invoiceKeys", List.of(chave));
        Map<String, Object> repetida = Map.of("id", "qr-2", "invoiceKeys", List.of(chave));
        var payload = Map.<String, Object>of("fixedExpenses", List.of(fatura), "variableExpenses", List.of(repetida));

        assertThatThrownBy(() -> service.upsertPorMes(utilizador.toString(), "2026-03", payload))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        erro -> assertThat(erro.getStatusCode().value()).isEqualTo(409));
        verify(repository).bloquearEscritasDoTitular(utilizador.toString());
        verify(repository).findByUserPublicIdAndMesReferencia(utilizador, "2026-03");
        verifyNoMoreInteractions(repository);
    }

    @Test
    void postgresSerializaTentativasEntreMesesEProtegeRevisoes() throws Exception {
        String jdbc = System.getenv("PROACT_QR_TEST_JDBC");
        assumeTrue(jdbc != null && jdbc.equals("jdbc:postgresql://127.0.0.1:55439/qr_test"),
                "Executar só contra o PostgreSQL descartável de faturas.");
        try (var sessions = new Configuration()
                .addAnnotatedClass(OrcamentoMensalEntity.class)
                .setProperty("hibernate.connection.url", jdbc)
                .setProperty("hibernate.connection.username", "qr_test")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
             var workers = Executors.newFixedThreadPool(2)) {
            String titular = UUID.randomUUID().toString();
            var primeira = Map.<String, Object>of("id", "qr-a", "nifEmitente", "123456789",
                    "numeroDocumento", "FT A/10", "atcud", "TEST1234-10", "amount", 25);
            var duplicada = Map.<String, Object>of("id", "qr-b",
                    "qrRaw", "A:123456789*D:FT*G:FT A/10*H:0", "amount", 25);
            var inicio = new CyclicBarrier(2);
            var marco = workers.submit(() -> {
                inicio.await(10, TimeUnit.SECONDS);
                return codigoGravacao(sessions, titular, "2026-03", snapshot("01", List.of(primeira)));
            });
            var abril = workers.submit(() -> {
                inicio.await(10, TimeUnit.SECONDS);
                return codigoGravacao(sessions, titular, "2026-04", snapshot("01", List.of(duplicada)));
            });
            int codigoMarco = marco.get(15, TimeUnit.SECONDS);
            int codigoAbril = abril.get(15, TimeUnit.SECONDS);
            assertThat(List.of(codigoMarco, codigoAbril)).containsExactlyInAnyOrder(200, 409);

            String mes = codigoMarco == 200 ? "2026-03" : "2026-04";
            String outroMes = codigoMarco == 200 ? "2026-04" : "2026-03";
            Map<String, Object> guardada = codigoMarco == 200 ? primeira : duplicada;
            var outra = Map.<String, Object>of("id", "qr-c", "nifEmitente", "123456789", "numeroDocumento", "FT A/11", "amount", 25);
            assertThat(codigoGravacao(sessions, titular, outroMes, snapshot("02", List.of(outra)))).isEqualTo(200);
            assertThat(codigoGravacao(sessions, UUID.randomUUID().toString(), mes, snapshot("03", List.of(primeira)))).isEqualTo(200);

            String revisao = sessions.fromTransaction(session -> (String) ((Map<?, ?>) servicePostgres(session)
                    .obterPorMes(titular, mes).orElseThrow()).get("revision"));
            var comRevisao = new java.util.HashMap<>(snapshot("04", List.of(guardada)));
            comRevisao.put("expectedRevision", revisao);
            var inicioRevisao = new CyclicBarrier(2);
            java.util.concurrent.Callable<Integer> gravarComRevisao = () -> {
                inicioRevisao.await(10, TimeUnit.SECONDS);
                return codigoGravacao(sessions, titular, mes, comRevisao);
            };
            var escritorA = workers.submit(gravarComRevisao);
            var escritorB = workers.submit(gravarComRevisao);
            assertThat(List.of(escritorA.get(15, TimeUnit.SECONDS), escritorB.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 412);

            // ATCUD também identifica a fatura se o número G não coincidir.
            String titularAtcud = UUID.randomUUID().toString();
            assertThat(codigoGravacao(sessions, titularAtcud, "2026-03", snapshot("05", List.of(primeira)))).isEqualTo(200);
            var mesmoAtcud = Map.<String, Object>of("id", "qr-d", "nifEmitente", "123456789",
                    "numeroDocumento", "FT B/99", "atcud", "test1234-10");
            assertThat(codigoGravacao(sessions, titularAtcud, "2026-04", snapshot("06", List.of(mesmoAtcud)))).isEqualTo(409);

            String titularHistorico = UUID.randomUUID().toString();
            sessions.inTransaction(session -> {
                for (String periodo : List.of("2025-01", "2025-02")) {
                    var historico = new OrcamentoMensalEntity();
                    historico.setUserPublicId(UUID.fromString(titularHistorico));
                    historico.setMesReferencia(periodo);
                    historico.setSnapshotJson(snapshot("00", List.of(primeira)));
                    historico.setClientUpdatedAt(java.time.Instant.parse("2025-01-01T00:00:00Z"));
                    session.persist(historico);
                }
            });
            assertThat(codigoGravacao(sessions, titularHistorico, "2025-01", snapshot("07", List.of(primeira)))).isEqualTo(200);
            assertThat(codigoGravacao(sessions, titularHistorico, "2025-03", snapshot("08", List.of(primeira)))).isEqualTo(409);
            sessions.inTransaction(session -> assertThat(servicePostgres(session).listarMeses(titularHistorico)).hasSize(2));
            if ("1".equals(System.getenv("PROACT_QR_TEST_BROWSER"))) validarClienteComServidor(sessions);
        }
    }

    private void validarClienteComServidor(SessionFactory sessions) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var mapper = new ObjectMapper();
        server.createContext("/invoice", exchange -> {
            try (exchange) {
                try {
                    Map<String, Object> payload = mapper.readValue(exchange.getRequestBody(), new TypeReference<>() {});
                    String mes = (String) payload.remove("month");
                    String titular = UUID.nameUUIDFromBytes(exchange.getRequestURI().getQuery()
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
                    Object gravada = sessions.fromTransaction(session -> new OrcamentoMensalController(servicePostgres(session))
                            .putPorMes(mes, payload, null, () -> titular).getBody());
                    byte[] resposta = mapper.writeValueAsBytes(gravada);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, resposta.length);
                    exchange.getResponseBody().write(resposta);
                } catch (ResponseStatusException erro) {
                    exchange.sendResponseHeaders(erro.getStatusCode().value(), -1);
                }
            }
        });
        server.start();
        try {
            var root = Path.of("..", "..").toAbsolutePath().normalize();
            var process = new ProcessBuilder("node", ".proact-validation/invoice-qr-browser.mjs")
                    .directory(root.toFile()).inheritIO();
            process.environment().put("PROACT_QR_HTTP", "http://127.0.0.1:" + server.getAddress().getPort());
            var browser = process.start();
            if (!browser.waitFor(90, TimeUnit.SECONDS)) {
                browser.destroyForcibly();
                throw new AssertionError("Tempo excedido na integração com o navegador");
            }
            assertThat(browser.exitValue()).isZero();
        } finally {
            server.stop(0);
        }
    }

    private int codigoGravacao(SessionFactory sessions, String titular, String mes, Map<String, Object> payload) {
        try {
            sessions.inTransaction(session -> servicePostgres(session).upsertPorMes(titular, mes, payload));
            return 200;
        } catch (ResponseStatusException erro) {
            return erro.getStatusCode().value();
        }
    }

    private OrcamentoMensalService servicePostgres(Session session) {
        return new OrcamentoMensalService(new JpaRepositoryFactory(session).getRepository(OrcamentoMensalRepository.class));
    }

    private OrcamentoMensalService service(Session session) {
        var real = new JpaRepositoryFactory(session).getRepository(OrcamentoMensalRepository.class);
        var repository = mock(OrcamentoMensalRepository.class, delegatesTo(real));
        doReturn(1).when(repository).bloquearEscritasDoTitular(org.mockito.ArgumentMatchers.anyString());
        return new OrcamentoMensalService(repository);
    }

    private Map<String, Object> snapshot(String segundos, List<Map<String, Object>> faturas) {
        return Map.of("updatedAt", "2026-03-05T12:00:" + segundos + "Z", "variableExpenses", faturas);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> faturas(OrcamentoMensalService service, String utilizador, String periodo) {
        Map<?, ?> snapshot = (Map<?, ?>) service.obterPorMes(utilizador, periodo).orElseThrow();
        return (List<Map<String, Object>>) snapshot.get("variableExpenses");
    }
}
