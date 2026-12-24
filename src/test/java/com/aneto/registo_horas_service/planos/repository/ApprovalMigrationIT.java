package com.aneto.registo_horas_service.planos.repository;

import java.sql.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import static org.junit.jupiter.api.Assertions.*;

class ApprovalMigrationIT {
    @Test void confirmedIdentitiesOnlyAndNoHistoryBeforeApproval() throws Exception {
        String url=System.getProperty("training.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/training_phase_one_test"));
        String user="training_test", password="training_local_test";
        try(var db=DriverManager.getConnection(url,user,password);var sql=db.createStatement()){
            sql.execute("""
                CREATE SCHEMA registos;
                CREATE SCHEMA auth;
                CREATE SCHEMA billing;
                CREATE TABLE auth.tb_users(public_id uuid primary key, role text, enabled boolean);
                CREATE TABLE registos.planos(id uuid primary key default gen_random_uuid(),nome_aluno text,
                    especialista text,conta_associada boolean default true,aluno_temp_id text,link text,
                    estado_plano text default 'ATIVO', estado_pedido text default 'FINALIZADO',
                    data_inicio date default current_date, data_fim date default current_date);
                CREATE TABLE registos.training_workout_session(plan_id uuid,username text);
                CREATE TABLE registos.exercise_history(plan_id text,username text,exercise_name text,registered_at timestamp);
                CREATE TABLE billing.training_access(plan_id uuid,access_state text,valid_until timestamptz);
                INSERT INTO auth.tb_users VALUES(gen_random_uuid(),'ESPECIALISTA',true),(gen_random_uuid(),'USER',true);
                INSERT INTO registos.planos(nome_aluno,especialista,link)
                    SELECT u.public_id::text,e.public_id::text,tag FROM auth.tb_users u,auth.tb_users e,
                    unnest(array['one','two','conflict','alias']) tag WHERE u.role='USER' AND e.role='ESPECIALISTA';
                UPDATE registos.planos SET nome_aluno='alias' WHERE link='alias';
                INSERT INTO registos.training_workout_session SELECT id,'other' FROM registos.planos WHERE link='conflict';
                INSERT INTO registos.exercise_history SELECT id::text,nome_aluno,'Teste',now() FROM registos.planos;
                """);
            var flyway=Flyway.configure().defaultSchema("registos").baselineOnMigrate(true)
                    .baselineVersion("44").locations("classpath:db/migration").target("45")
                    .dataSource(url,user,password).load();
            assertEquals(1,flyway.migrate().migrationsExecuted);
            flyway.validate();
            assertEquals(0,flyway.migrate().migrationsExecuted);
            assertEquals(0,count(sql,"select count(cliente_id) from registos.planos"));
            sql.execute("update registos.planos set cliente_id=nome_aluno::uuid where link in ('one','two')");
            assertEquals(0,count(sql,"select count(aprovado_em) from registos.planos"));
            String query=ExerciseHistoryRepository.class.getDeclaredMethod(
                "findByUsernameAndExerciseNameOrderByRegisteredAtDesc",String.class,String.class)
                .getAnnotation(Query.class).value().replace(":username","(select public_id::text from auth.tb_users where role='USER')")
                .replace(":exerciseName","'Teste'");
            String history="select count(*) from ("+query+") permitted";
            assertEquals(0,count(sql,history));
            sql.execute("update registos.planos set aprovado_em=now(),aprovado_por=especialista::uuid where link='one'");
            assertEquals(1,count(sql,history));
            sql.execute("insert into billing.training_access select id,'ACTIVE',now()-interval '1 minute' from registos.planos where link='one'");
            assertEquals(0,count(sql,history));
            assertEquals(4,count(sql,"select count(*) from registos.exercise_history"));
            sql.execute("""
                ALTER TABLE auth.tb_users ADD COLUMN username text;
                ALTER TABLE registos.planos ADD COLUMN data_update date DEFAULT current_date,
                    ADD COLUMN data_fechado timestamp, ADD COLUMN semana_ciclo int;
                CREATE TABLE registos.plano_dados(link text,dados jsonb);
                CREATE TABLE registos.training_session_observation(subject text);
                CREATE TABLE registos.training_prescription_assignment(practitioner_id uuid,
                    specialist_id uuid,granted_at timestamptz,revoked_at timestamptz);
                """);
            String candidates=PlanoRepository.class.getDeclaredMethod("assignedPractitioners",String.class)
                    .getAnnotation(Query.class).value().replace(":specialist",
                        "(SELECT public_id::text FROM auth.tb_users WHERE role='ESPECIALISTA')");
            var selected="select count(*) from ("+candidates+") eligible";
            assertEquals(1,count(sql,selected));
            sql.execute("update registos.planos set especialista=gen_random_uuid()::text where link='two'");
            assertEquals(0,count(sql,selected));
            sql.execute("insert into registos.training_prescription_assignment select u.public_id,e.public_id,now(),null from auth.tb_users u,auth.tb_users e where u.role='USER' and e.role='ESPECIALISTA'");
            assertEquals(1,count(sql,selected));
        }
    }

    private int count(Statement sql,String query) throws SQLException {
        try(var rows=sql.executeQuery(query)){assertTrue(rows.next());return rows.getInt(1);}
    }
}
