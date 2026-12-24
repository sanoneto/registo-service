package com.aneto.registo_horas_service.planos.repository;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.sql.*;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class ExclusiveRequestPostgresIT {
    private final String url=System.getProperty("queue.pg.url", "");
    private Connection connect() throws SQLException {
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/queue_test"));
        return DriverManager.getConnection(url, "training_test", "training_local_test");
    }

    private int claim(UUID id, UUID actor, CyclicBarrier start) throws Exception {
        String sql=PlanoRepository.class.getMethod("claimOpenRequest", UUID.class, UUID.class)
                .getAnnotation(Query.class).value().replace(":actor","?").replace(":id","?");
        try(var db=connect(); var command=db.prepareStatement(sql)) {
            db.setAutoCommit(false);
            command.setObject(1,actor);
            command.setObject(2,id);
            command.setObject(3,actor);
            if(start!=null) start.await(5,TimeUnit.SECONDS);
            int changed=command.executeUpdate();
            db.commit();
            return changed;
        }
    }

    @Test void onlyOneEligibleSpecialistWinsAndNoClinicalDataIsListed() throws Exception {
        UUID id=UUID.randomUUID(), selected=UUID.randomUUID(), client=UUID.randomUUID(),
                a=UUID.randomUUID(), b=UUID.randomUUID(), excluded=UUID.randomUUID();
        try(var db=connect();var stmt=db.createStatement()) {
            stmt.execute("""
                CREATE SCHEMA registos;
                CREATE SCHEMA auth;
                CREATE TABLE auth.tb_users(public_id uuid,username text,enabled boolean,role text);
                CREATE TABLE registos.personal_access(account_id uuid,plan text);
                CREATE TABLE registos.planos(id uuid PRIMARY KEY,especialista text,estado_pedido text,
                    estado_plano text,conta_associada boolean,aluno_temp_id text,cliente_id uuid,
                    nome_aluno text,aprovado_em timestamptz,aprovado_por uuid,data_fim date,
                    data_create date,versao bigint DEFAULT 0);
                INSERT INTO auth.tb_users VALUES ('%1$s','client',true,'USER'),('%2$s','a',true,'ESPECIALISTA'),
                    ('%3$s','b',true,'ESPECIALISTA'),('%4$s','excluded',true,'ESPECIALISTA');
                INSERT INTO registos.personal_access VALUES ('%2$s','PLANOS_TREINOS'),('%3$s','PLANOS_TREINOS');
                INSERT INTO registos.planos(id,especialista,estado_pedido,estado_plano,conta_associada,cliente_id,nome_aluno)
                VALUES ('%5$s','Sem Especialista','PENDENTE','ATIVO',true,'%1$s','%1$s'),
                       ('%6$s','%2$s','PENDENTE','ATIVO',true,'%1$s','%1$s');
                """.formatted(client,a,b,excluded,id,selected));
            String list=PlanoRepository.class.getMethod("openRequests").getAnnotation(Query.class).value();
            try(var rows=stmt.executeQuery(list)) {
                assertEquals(1, rows.getMetaData().getColumnCount());
                assertTrue(rows.next());
                assertEquals(id,rows.getObject(1));
                assertFalse(rows.next());
            }
            assertEquals(0,claim(selected,b,null));
            assertEquals(0,claim(id,excluded,null));
            assertEquals(0,claim(id,client,null));
            var barrier=new CyclicBarrier(2);
            try(var pool=Executors.newFixedThreadPool(2)) {
                var one=pool.submit(()->claim(id,a,barrier));
                var two=pool.submit(()->claim(id,b,barrier));
                int winner=one.get(10,TimeUnit.SECONDS);
                assertEquals(1,winner+two.get(10,TimeUnit.SECONDS));
                try(var row=stmt.executeQuery("select especialista,versao,aprovado_em,estado_pedido from registos.planos where id='"+id+"'")) {
                    assertTrue(row.next());
                    assertEquals((winner==1?a:b).toString(),row.getString(1));
                    assertEquals(1,row.getLong(2));
                    assertNull(row.getObject(3));
                    assertEquals("PENDENTE",row.getString(4));
                }
            }
            assertFalse(stmt.executeQuery(list).next());
        }
    }
}
