package com.aneto.registo_horas_service.faturas.repository;

import com.aneto.registo_horas_service.faturas.modelos.AuditoriaMembro;
import org.springframework.data.repository.Repository;

import java.util.UUID;

public interface AuditoriaMembroRepository extends Repository<AuditoriaMembro, UUID> {
    AuditoriaMembro save(AuditoriaMembro auditoria);
}
