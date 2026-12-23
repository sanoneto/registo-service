package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import com.aneto.registo_horas_service.registoHoras.repository.OrcamentoMensalRepository;
import com.aneto.registo_horas_service.registoHoras.service.OrcamentoMensalService.Rule;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="BUDGET_DEV_39", matches="isolated")
class OrcamentoRevisionsTest {
    @Test void testPostgres() {
        try(var sessions=new Configuration().addAnnotatedClass(OrcamentoMensalEntity.class)
            .setProperty("hibernate.connection.url","jdbc:postgresql://127.0.0.1:55439/budget_dev")
            .setProperty("hibernate.connection.username","qr_test")
            .setProperty("hibernate.hbm2ddl.auto","none").buildSessionFactory();
            var session=sessions.openSession()) {
            var tx=session.beginTransaction();
            try {
                session.createNativeMutationQuery("SET LOCAL ROLE pa_horas_backend").executeUpdate();
                var service=new OrcamentoMensalService(new JpaRepositoryFactory(session).getRepository(OrcamentoMensalRepository.class));
                String a=UUID.randomUUID().toString(), b=UUID.randomUUID().toString(), month="2098-01";
                var controller = new com.aneto.registo_horas_service.registoHoras.controller.OrcamentoMensalController(service);
                var user = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                    a,null,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
                assertThatThrownBy(()->controller.administration(user)).isInstanceOf(ResponseStatusException.class);
                assertThatThrownBy(()->controller.publish(user,null)).isInstanceOf(ResponseStatusException.class);
                var rule=new Rule("502011475","groceries",null,null,null,null);
                assertThat(service.prefer(a,List.of(rule))).hasSize(1);
                assertThat(service.prefer(a,List.of(rule))).hasSize(1);
                assertThat(service.preferences(b)).isEmpty();
                assertThatThrownBy(()->service.prefer(a,List.of(new Rule(rule.nif(),"other",null,null,null,null))))
                    .isInstanceOf(ResponseStatusException.class);
                assertThat(service.catalogue(true)).hasSizeGreaterThanOrEqualTo(300);
                var first=(Map<?,?>)service.catalogue(true).getFirst();
                int count=service.catalogue(false).size();
                service.publish(a,new Rule(first.get("nif").toString(),"other",UUID.fromString(first.get("revision").toString()),
                    "Teste",false,"https://example.org"));
                assertThat(service.catalogue(false)).hasSize(count-1);

                var data=new LinkedHashMap<String,Object>();
                data.put("monthKey",month);
                data.put("updatedAt","2098-01-01T10:00:00Z");
                data.put("expectedRevision",null);
                data.put("requestId",UUID.randomUUID().toString());
                for(String key:List.of("fixedExpenses","variableExpenses","incomes","savings"))data.put(key,List.of());
                data.put("mealAllowance",Map.of("enabled",false));
                var original=service.upsertPorMes(a,month,data);
                session.clear();
                assertThat(service.upsertPorMes(a,month,data).get("revision")).isEqualTo(original.get("revision"));
                assertThat(service.history(a,month,0)).isEmpty();
                var base=(Map<?,?>)service.obterPorMes(a,month).orElseThrow();
                data.put("expectedRevision",base.get("revision"));
                data.put("expectedServerTime",base.get("serverUpdatedAt"));
                data.put("requestId",UUID.randomUUID().toString());
                data.put("incomes",List.of(Map.of("amount",500)));
                service.upsertPorMes(a,month,data);
                session.clear();
                assertThat(service.history(b,month,0)).isEmpty();
                assertThat(service.history(a,"2098-02",0)).isEmpty();
                var previous=(Map<?,?>)service.history(a,month,0).getFirst();
                data.put("restoreFrom",previous.get("id"));
                data.put("requestId",UUID.randomUUID().toString());
                assertThatThrownBy(()->service.upsertPorMes(a,month,data)).isInstanceOf(ResponseStatusException.class);
                var latest=(Map<?,?>)service.obterPorMes(a,month).orElseThrow();
                data.put("expectedRevision",latest.get("revision"));
                data.put("expectedServerTime",latest.get("serverUpdatedAt"));
                assertThat(service.upsertPorMes(a,month,data).get("incomes")).isEqualTo(List.of());
                assertThat(service.history(a,month,0)).hasSize(2);
                data.put("expectedRevision",null);
                data.put("expectedServerTime",null);
                assertThatThrownBy(()->service.upsertPorMes(b,month,data))
                   .isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(404));
                assertThat(service.obterPorMes(b,month)).isEmpty();

                // Legacy records identify the month with mesReferencia alone.
                var legacy=new OrcamentoMensalEntity();
                legacy.setUserPublicId(UUID.fromString(b));
                legacy.setMesReferencia(month);
                legacy.setSnapshotJson(Map.of("userKey",b,"mesReferencia",month,"schemaVersion",1,
                    "receitas",List.of(),"despesas",List.of(),"metaPoupanca",75));
                session.persist(legacy);
                session.flush();
                session.clear();
                var legacyBase=(Map<?,?>)service.obterPorMes(b,month).orElseThrow();
                data.remove("restoreFrom");
                data.put("expectedServerTime",legacyBase.get("serverUpdatedAt"));
                data.put("requestId",UUID.randomUUID().toString());
                var edited=service.upsertPorMes(b,month,data);
                session.clear();
                var stored=(Map<?,?>)service.history(b,month,0).getFirst();
                data.put("expectedServerTime",edited.get("serverUpdatedAt"));
                data.put("expectedRevision",edited.get("revision"));
                data.put("restoreFrom",stored.get("id"));
                data.put("requestId",UUID.randomUUID().toString());
                assertThat(service.upsertPorMes(b,month,data).get("metaPoupanca")).isEqualTo(75);
                assertThat(service.history(b,month,0)).hasSize(2);
            } finally {tx.rollback();}
        }
    }
}
