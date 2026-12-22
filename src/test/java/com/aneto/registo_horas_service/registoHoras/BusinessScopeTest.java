package com.aneto.registo_horas_service.registoHoras;

import com.aneto.registo_horas_service.registoHoras.dto.BusinessHours.*;
import com.aneto.registo_horas_service.registoHoras.repository.BusinessRepository;
import com.aneto.registo_horas_service.registoHoras.repository.RegistroHorasRepository;
import com.aneto.registo_horas_service.registoHoras.service.BusinessHoursService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties={"spring.jpa.hibernate.ddl-auto=none","spring.flyway.enabled=false","spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
@Import({BusinessRepository.class,BusinessHoursService.class})
class BusinessScopeTest {
    @Autowired JdbcTemplate db;
    @Autowired BusinessHoursService service;
    @Autowired RegistroHorasRepository personal;
    UUID a=UUID.randomUUID(), b=UUID.randomUUID(), owner=UUID.randomUUID(), reader=UUID.randomUUID();
    Project project=new Project("Obra", "Cliente A", 50, new BigDecimal("22.50"), BigDecimal.TEN, true);

    void member(UUID c, UUID u, String role) {
        db.update("INSERT INTO registos.faturas_membro(id,empresa_id,user_public_id,papel,ativo) VALUES (?,?,?,?,true)", UUID.randomUUID(),c,u,role);
    }
    @BeforeEach void setup() {
        db.update("INSERT INTO registos.faturas_empresa VALUES (?, 'A','990000001'),(?, 'B','990000002')",a,b);
        for (UUID company : java.util.List.of(a, b)) {
            db.update("""
                INSERT INTO billing.dashboard_trials(scope_key,account_id,company_id,plan,granted_by,started_at,expires_at)
                VALUES (?,?,?,'PROACT_EMPRESAS',?,now(),now()+interval '15 days')
                """, "company:" + company, owner, company, owner);
        }
        member(a,owner,"PROPRIETARIO"); member(b,owner,"GESTOR"); member(a,reader,"LEITOR");
        service.project(owner,a,project);
    }
    Entry entry() {
        var id=service.read(owner,a).projects().get(0).id();
        return new Entry(id,LocalDate.of(2026,1,1),LocalTime.NOON,LocalTime.of(12,1));
    }

    @Test void twoCompaniesSameNameDifferentClients() {
        service.project(owner,b,new Project("Obra","Cliente B",90,BigDecimal.ONE,BigDecimal.ZERO,false));
        service.log(owner,a,entry());
        assertEquals(2,service.visible(owner).size());
        assertEquals(1,service.read(owner,a).entries().get(0).minutes());
        assertTrue(service.read(owner,b).entries().isEmpty());
        assertEquals("Cliente B",service.read(owner,b).projects().get(0).client());
        assertThrows(AccessDeniedException.class,()->service.log(owner,b,entry()));
    }
    @Test void noCrossRead() {
        assertThrows(AccessDeniedException.class,()->service.read(reader,b));
    }
    @Test void inactiveCannotRead() {
        db.update("UPDATE registos.faturas_membro SET ativo=false WHERE empresa_id=? AND user_public_id=?",a,owner);
        assertThrows(AccessDeniedException.class,()->service.read(owner,a));
    }
    @Test void readerCannotExportOrWrite() {
        var view=service.read(reader,a);
        assertFalse(view.financial()); assertFalse(view.write());
        assertNull(view.projects().get(0).client()); assertNull(view.projects().get(0).cost());
        assertNull(view.projects().get(0).hourlyRate());
        assertThrows(AccessDeniedException.class,()->service.project(reader,a,project));
    }
    @Test void operatorSeesOwnOnly() {
        var worker=UUID.randomUUID(); member(a,worker,"OPERADOR");
        service.log(owner,a,entry()); service.log(worker,a,entry());
        assertEquals(2,service.read(owner,a).entries().size());
        assertEquals(1,service.read(worker,a).entries().size());
        assertTrue(service.read(reader,a).entries().isEmpty());
    }
    @Test void lockAndDuplicateQuery() {
        assertEquals(1,personal.lockOwner(owner.toString()));
        assertEquals(0,personal.duplicates(owner.toString(),"Test",LocalDate.of(2026,1,1),LocalTime.NOON,LocalTime.of(13,0),null));
    }
}
