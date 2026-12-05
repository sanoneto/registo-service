package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.planos.enums.AbsenceStatus;
import com.aneto.registo_horas_service.registoHoras.dto.request.AbsenceRequest;
import com.aneto.registo_horas_service.registoHoras.models.Absence;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface AbsenceService {
    Absence registerAbsence(AbsenceRequest absenceRequest);

    Page<Absence> getAbsencesPage(String userName, AbsenceStatus status, Pageable pageable);

    void deleteByPublicId(String publicId);

    Optional<Absence> updateAbsenceStatus(String publicId, AbsenceStatus newStatus);

}
