package com.aneto.registo_horas_service.planos.repository;


import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanoDadosRepository extends JpaRepository<PlanoDados, String> {
}