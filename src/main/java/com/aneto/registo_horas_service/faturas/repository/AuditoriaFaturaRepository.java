package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.AuditoriaFatura;
import org.springframework.data.repository.Repository;
import java.util.UUID;

public interface AuditoriaFaturaRepository extends Repository<AuditoriaFatura, UUID> {
    AuditoriaFatura save(AuditoriaFatura evento);
}
