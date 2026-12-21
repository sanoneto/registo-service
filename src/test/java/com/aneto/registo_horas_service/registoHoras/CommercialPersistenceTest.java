package com.aneto.registo_horas_service.registoHoras;

import com.aneto.registo_horas_service.registoHoras.dto.CommercialSettings;
import com.aneto.registo_horas_service.registoHoras.repository.HoursCommercialRepository;
import com.aneto.registo_horas_service.registoHoras.service.CommercialService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties={"spring.jpa.hibernate.ddl-auto=none","spring.flyway.enabled=false"})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class CommercialPersistenceTest {
    @Autowired HoursCommercialRepository repository;

    @Test void privateSettingsAndVersionCheck() throws Exception {
        var service = new CommercialService(repository, new ObjectMapper());
        var data = new CommercialSettings(null, List.of("Studio"), List.of());
        var saved = service.save("a", data);
        assertEquals(saved, service.read("a"));
        assertTrue(service.read("b").clients().isEmpty());
        assertThrows(ResponseStatusException.class, () -> service.save("a", data));
    }
}

