package com.aneto.registo_horas_service.nutrition.diary;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties={"spring.jpa.hibernate.ddl-auto=none","spring.flyway.enabled=false"})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class DiaryPlansPostgresIT {
    @Autowired DiaryMeals meals;
    @Autowired JdbcTemplate db;

    @Test void onlyMyLinkedActivePlans() {
        assertTrue(db.getDataSource() != null);
        assertEquals("postgres",db.queryForObject("select current_database()",String.class));
        db.execute("create schema registos");
        db.execute("create table registos.planos(id uuid,cliente_id uuid,estado_plano text,conta_associada boolean,data_inicio date,retirado_em timestamp)");
        UUID me=UUID.randomUUID(), id=UUID.randomUUID();
        db.update("insert into registos.planos values(?,?,'ATIVO',true,current_date,null)",id,me);
        db.update("insert into registos.planos values(gen_random_uuid(),?,'ATIVO',false,current_date,null), (gen_random_uuid(),?,'ATIVO',true,current_date,now()),(gen_random_uuid(),?,'FECHADO',true,current_date,null)",me,me,me);
        assertEquals(List.of(id),meals.activePlans(me));
        assertTrue(meals.activePlans(UUID.randomUUID()).isEmpty());
    }
}
