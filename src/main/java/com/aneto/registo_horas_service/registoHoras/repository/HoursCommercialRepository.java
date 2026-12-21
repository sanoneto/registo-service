package com.aneto.registo_horas_service.registoHoras.repository;

import com.aneto.registo_horas_service.registoHoras.models.HoursCommercial;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HoursCommercialRepository extends JpaRepository<HoursCommercial, String> {}
