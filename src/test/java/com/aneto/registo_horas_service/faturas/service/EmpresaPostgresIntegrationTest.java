package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.exception.UltimoProprietarioException;
import com.aneto.registo_horas_service.faturas.modelos.Empresa;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(EmpresaPostgresIntegrationTest.Config.class)
@EnabledIfSystemProperty(named = "faturas.pg.port", matches = "[0-9]{2,5}")
class EmpresaPostgresIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired EmpresaService service;
    private static final AtomicInteger NIF = new AtomicInteger(100_000_000);

    @Test
    void aplicaMigracaoAdicionalEPreservaDadosExistentes() {
        assertEquals("preservado", jdbc.queryForObject("select valor from registos.fixture_v8", String.class));
        assertEquals(13, jdbc.queryForObject("""
                select count(*) from registos.flyway_schema_history
                where type = 'SQL' and success and checksum is not null
                """, Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from registos.exercise_catalog_metadata where exercise_id=900001", Integer.class));
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from registos.flyway_schema_history where version = '9' and success
                """, Integer.class));
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from registos.flyway_schema_history where version = '22' and success
                """, Integer.class));
    }

    @Test
    void isolaEmpresasEAuditaUmaVezCadaAlteracao() {
        UUID proprietario = UUID.randomUUID();
        UUID segundoProprietario = UUID.randomUUID();
        UUID alvo = UUID.randomUUID();
        UUID primeira = criarEmpresa(proprietario);
        UUID segunda = criarEmpresa(segundoProprietario);

        assertEquals(List.of(primeira), service.listarEmpresas(proprietario).stream().map(e -> e.id()).toList());
        assertThrows(AccessDeniedException.class, () -> service.consultarEmpresa(segunda, proprietario));
        assertThrows(AccessDeniedException.class, () -> service.listarMembros(segunda, proprietario));
        assertThrows(AccessDeniedException.class, () -> service.atribuirPapel(segunda, proprietario, alvo, LEITOR));
        assertThrows(AccessDeniedException.class, () -> service.revogarMembro(segunda, proprietario, segundoProprietario));

        assertEquals(LEITOR, service.atribuirPapel(primeira, proprietario, alvo, LEITOR).papel());
        service.atribuirPapel(primeira, proprietario, alvo, LEITOR);
        assertEquals(1, service.listarEmpresas(alvo).size());
        service.revogarMembro(primeira, proprietario, alvo);
        service.revogarMembro(primeira, proprietario, alvo);
        assertTrue(service.listarEmpresas(alvo).isEmpty());
        assertThrows(AccessDeniedException.class, () -> service.consultarEmpresa(primeira, alvo));
        assertEquals(2, contarAuditoria(primeira));
        assertEquals(0, contarAuditoria(segunda));
    }

    @Test
    void postgresRejeitaDuplicacaoDePertençaEReferenciasEntreEmpresas() {
        UUID primeiro = UUID.randomUUID();
        UUID segundo = UUID.randomUUID();
        UUID primeira = criarEmpresa(primeiro);
        criarEmpresa(segundo);

        assertThrows(DataIntegrityViolationException.class, () -> inserirProprietario(primeira, primeiro));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                insert into registos.faturas_membro_auditoria
                    (id, empresa_id, autor_user_public_id, membro_user_public_id, papel_atual, ocorrido_em)
                values (?, ?, ?, ?, 'LEITOR', now())
                """, UUID.randomUUID(), primeira, primeiro, segundo));
        assertEquals(0, contarAuditoria(primeira));
    }

    @Test
    void revogacoesConcorrentesPreservamUltimoProprietario() throws Exception {
        UUID primeiro = UUID.randomUUID();
        UUID segundo = UUID.randomUUID();
        UUID empresa = criarEmpresa(primeiro);
        inserirProprietario(empresa, segundo);
        var iniciar = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> revogarDepoisDe(iniciar, empresa, primeiro));
            var b = pool.submit(() -> revogarDepoisDe(iniciar, empresa, segundo));
            iniciar.countDown();
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }

        assertEquals(1, jdbc.queryForObject("""
                select count(*) from registos.faturas_membro
                where empresa_id = ? and ativo and papel = 'PROPRIETARIO'
                """, Integer.class, empresa));
        assertEquals(1, contarAuditoria(empresa));
    }

    private boolean revogarDepoisDe(CountDownLatch iniciar, UUID empresa, UUID ator) throws InterruptedException {
        assertTrue(iniciar.await(5, TimeUnit.SECONDS));
        try {
            service.revogarMembro(empresa, ator, ator);
            return true;
        } catch (UltimoProprietarioException conflito) {
            return false;
        }
    }

    private UUID criarEmpresa(UUID proprietario) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into registos.faturas_empresa (id, denominacao, nif) values (?, ?, ?)",
                id, "Empresa de teste", String.valueOf(NIF.incrementAndGet()));
        inserirProprietario(id, proprietario);
        return id;
    }

    private void inserirProprietario(UUID empresa, UUID proprietario) {
        jdbc.update("""
                insert into registos.faturas_membro (id, empresa_id, user_public_id, papel, ativo)
                values (?, ?, ?, 'PROPRIETARIO', true)
                """, UUID.randomUUID(), empresa, proprietario);
    }

    private int contarAuditoria(UUID empresa) {
        return jdbc.queryForObject("""
                select count(*) from registos.faturas_membro_auditoria where empresa_id = ?
                """, Integer.class, empresa);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = EmpresaRepository.class)
    @Import(EmpresaService.class)
    static class Config {
        @Bean
        DataSource dataSource() {
            int port = Integer.parseInt(System.getProperty("faturas.pg.port"));
            return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port + "/faturas_fase1_test"
                    + "?connectTimeout=5&socketTimeout=10", "postgres", "");
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        Flyway flyway(DataSource dataSource, JdbcTemplate jdbc) {
            jdbc.execute("create schema if not exists registos");
            jdbc.execute("create table if not exists registos.fixture_v8 (valor text not null)");
            jdbc.update("insert into registos.fixture_v8 select 'preservado' where not exists (select 1 from registos.fixture_v8)");
            if (Boolean.FALSE.equals(jdbc.queryForObject(
                    "select to_regclass('registos.flyway_schema_history') is not null", Boolean.class))) {
                jdbc.execute("create table registos.registos_horas(public_id uuid primary key, has_audit_history boolean not null default false)");
                jdbc.execute("create table registos.registo_historico(registo_public_id text not null)");
                jdbc.execute("create table registos.exercises(id bigint primary key, video_url text)");
                jdbc.execute("insert into registos.exercises values (900001,'https://video.example.invalid/fixture')");
                Flyway.configure().dataSource(dataSource).defaultSchema("registos").baselineVersion("0")
                        .baselineOnMigrate(true).target("8").load().migrate();
            }
            var flyway = Flyway.configure().dataSource(dataSource).defaultSchema("registos")
                    .baselineOnMigrate(false).load();
            flyway.migrate();
            flyway.validate();
            return flyway;
        }

        @Bean
        @DependsOn("flyway")
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan(Empresa.class.getPackageName());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate",
                    "hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(jakarta.persistence.EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }
}
