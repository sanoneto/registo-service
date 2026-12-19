package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.dto.CriarEmpresaRequest;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa;
import com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(AprovisionamentoEmpresaPostgresIntegrationTest.Config.class)
@TestPropertySource(properties = "faturas.provisionamento.contas=3d30673a-37ce-4041-97b9-a64129c76c74")
@EnabledIfSystemProperty(named = "faturas.pg.port", matches = "[0-9]{2,5}")
class AprovisionamentoEmpresaPostgresIntegrationTest {
    private static final UUID AUTORIZADO = UUID.fromString("3d30673a-37ce-4041-97b9-a64129c76c74");
    @Autowired AprovisionamentoEmpresaService service;
    @Autowired EmpresaService empresas;
    @Autowired JdbcTemplate jdbc;

    @Test
    void atribuiPropriedadeAoAtorAutenticadoEDuplicadosNaoCriamAuditoria() {
        var pedido = new CriarEmpresaRequest(" Empresa sintética de aprovisionamento ", "299000006");
        var externo = UUID.randomUUID();
        assertFalse(service.permitido(null));
        assertFalse(service.permitido(externo));
        assertThrows(AccessDeniedException.class, () -> service.criar(externo, pedido));
        assertEquals(0, jdbc.queryForObject("select count(*) from registos.faturas_empresa where nif=?",
                Integer.class, pedido.nif()));

        var criada = service.criar(AUTORIZADO, pedido);
        assertEquals("Empresa sintética de aprovisionamento", criada.denominacao());
        assertEquals(PapelEmpresa.PROPRIETARIO, criada.papel());
        assertEquals(Set.of(PermissaoEmpresa.values()), criada.permissoes());
        assertEquals(criada, empresas.consultarEmpresa(criada.id(), AUTORIZADO));
        assertThrows(AccessDeniedException.class, () -> empresas.consultarEmpresa(criada.id(), externo));
        assertEquals(HttpStatus.CONFLICT, assertThrows(FaturaPedidoException.class,
                () -> service.criar(AUTORIZADO, pedido)).getEstado());
        assertEquals(1, jdbc.queryForObject("""
                select count(*) from registos.faturas_membro_auditoria
                where empresa_id=? and autor_user_public_id=? and membro_user_public_id=?
                and papel_anterior is null and papel_atual='PROPRIETARIO'
                """, Integer.class, criada.id(), AUTORIZADO, AUTORIZADO));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = EmpresaRepository.class)
    @Import({EmpresaService.class, AprovisionamentoEmpresaService.class})
    static class Config extends EmpresaPostgresIntegrationTest.Config {
        @Bean
        @Override
        Flyway flyway(DataSource dataSource, JdbcTemplate jdbc) {
            jdbc.execute("create schema if not exists registos");
            jdbc.execute("create schema if not exists billing");
            jdbc.execute("create schema if not exists auth");
            jdbc.execute("create table if not exists auth.tb_users(public_id uuid primary key)");
            jdbc.execute("create table if not exists registos.fixture_j2(valor text)");
            jdbc.execute("""
                    DO $$ BEGIN
                        IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'pa_horas_backend') THEN
                            CREATE ROLE pa_horas_backend;
                        END IF;
                    END $$;
                    """);
            var flyway = Flyway.configure().dataSource(dataSource).defaultSchema("registos")
                    .baselineVersion("22").baselineOnMigrate(true).load();
            flyway.migrate();
            flyway.validate();
            return flyway;
        }
    }

    @Test
    void revogaContaLegadaSemRetirarEmpresasEAuditaConcessoesSemDuplicar() {
        var admin = UUID.randomUUID();
        var novaConta = UUID.randomUUID();
        jdbc.update("insert into auth.tb_users values (?), (?)", AUTORIZADO, novaConta);
        assertTrue(service.consultarAutorizacao(AUTORIZADO));
        assertFalse(service.consultarAutorizacao(novaConta));
        var pedido = new CriarEmpresaRequest("Empresa anterior à revogação", "299000007");
        var existente = service.criar(AUTORIZADO, pedido);

        assertFalse(service.alterarAutorizacao(admin, AUTORIZADO, false));
        assertFalse(service.alterarAutorizacao(admin, AUTORIZADO, false));
        assertThrows(AccessDeniedException.class, () -> service.criar(AUTORIZADO, pedido));
        assertEquals(existente, empresas.consultarEmpresa(existente.id(), AUTORIZADO));
        assertTrue(service.alterarAutorizacao(admin, novaConta, true));
        assertTrue(service.permitido(novaConta));
        assertTrue(service.alterarAutorizacao(admin, AUTORIZADO, true));
        assertTrue(service.permitido(AUTORIZADO));
        assertEquals(3, jdbc.queryForObject("""
                select count(*) from registos.faturas_aprovisionamento_auditoria
                where autor_id = ? and permitido_antes <> permitido
                """, Integer.class, admin));
        assertEquals(Boolean.FALSE, jdbc.queryForObject("""
                select has_table_privilege('pa_horas_backend', 'registos.faturas_aprovisionamento_auditoria', 'DELETE')
                """, Boolean.class));
    }
}
