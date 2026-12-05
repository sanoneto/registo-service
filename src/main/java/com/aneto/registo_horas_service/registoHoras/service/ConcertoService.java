package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.dto.response.ConcertoDTO;

import java.util.List;

public interface ConcertoService {
    List<ConcertoDTO> buscarConcertosDePortugal();
}