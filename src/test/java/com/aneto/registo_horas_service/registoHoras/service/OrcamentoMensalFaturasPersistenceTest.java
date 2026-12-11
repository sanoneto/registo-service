package com.aneto.registo_horas_service.registoHoras.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import com.aneto.registo_horas_service.registoHoras.repository.OrcamentoMensalRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Session;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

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

    private OrcamentoMensalService service(Session session) {
        var repository = new JpaRepositoryFactory(session).getRepository(OrcamentoMensalRepository.class);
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
