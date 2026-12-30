package com.aneto.registo_horas_service.nutrition.diary;

import com.aneto.registo_horas_service.planos.service.NutritionService;
import com.aneto.registo_horas_service.planos.service.NutritionService.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.access.AccessDeniedException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties={"spring.jpa.hibernate.ddl-auto=none","spring.flyway.enabled=false"},showSql=false)
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class CoachDiary36PostgresIT {
    @Autowired JdbcTemplate db;
    @Autowired DiaryMeals meals;
    @Autowired WaterLogs water;

    @Test void onlyOwnerPublishedUnambiguousMealsAndWater() throws Exception {
        assertEquals("coach_test",db.queryForObject("select current_database()",String.class));
        db.execute("create schema registos");
        db.execute(Files.readString(Path.of("src/main/resources/db/migration/V51__individual_nutrition_diary.sql")));
        db.execute("create table registos.planos(id uuid,cliente_id uuid,estado_plano text,conta_associada boolean,data_inicio date,retirado_em timestamp)");
        var owner=UUID.randomUUID();
        var plan=UUID.randomUUID();
        var day=LocalDate.of(2026,6,7);
        db.update("insert into registos.planos values(?,?,'ATIVO',true,current_date,null)",plan,owner);
        for(var id:List.of(owner,UUID.randomUUID())){
            var log=new WaterLog();
            log.ownerId=id;log.id=UUID.randomUUID();log.day=day;log.ml=id.equals(owner)?350:2000;
            water.saveAndFlush(log);
            var meal=new DiaryMeal();
            meal.id=UUID.randomUUID();meal.ownerId=id;meal.day=day;meal.slot="Almoço";
            meal.items=List.of(new DiaryCatalog.Item(new DiaryCatalog.Food(1,"Teste",null,null,null,null),
                "synthetic",BigDecimal.ONE,"g",BigDecimal.TEN));
            meals.saveAndFlush(meal);
        }
        var auth=new UsernamePasswordAuthenticationToken(owner.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        var gate=mock(DiaryController.class);
        var nutrition=mock(NutritionService.class);
        var lunch=new Meal("12:00","Almoço","",List.of(new Portion(1,10)));
        var snack=new Meal("16:00","Lanche","",List.of(new Portion(2,20)));
        var result=new Result(new Draft("","",List.of(lunch,snack,snack)),List.of(),null,"TEST");
        var pub=new Revision(1,"PUBLISHED",Instant.parse("2026-06-06T09:00:00Z"),result);
        when(nutrition.view(plan,auth)).thenReturn(new View(false,false,List.of(),
            List.of(pub,new Revision(2,"DRAFT",Instant.now(),null)),Map.of()));
        var reader=new CoachDiaryReader(Optional.of(gate),meals,water,nutrition);
        var days=reader.read(auth,plan,day.minusDays(1),day);
        assertEquals(0,days.getFirst().planned());
        assertEquals(new CoachDiaryReader.Day(day,1,3,1,1,350L),days.getLast());
        var rows=meals.findByOwnerIdAndDayBetweenOrderByDay(owner,day,day);
        assertEquals(0,CoachDiaryReader.compare(day,List.of(lunch,lunch),rows,null).comparable());
        when(gate.freePilotEnabled()).thenReturn(true);
        when(gate.quota(auth)).thenReturn(new FreePilot.Quota("invited",0,""));
        assertThrows(AccessDeniedException.class,()->reader.read(auth,plan,day,day));
        assertEquals(2,water.count());
        assertEquals(2,meals.count());
    }
}
