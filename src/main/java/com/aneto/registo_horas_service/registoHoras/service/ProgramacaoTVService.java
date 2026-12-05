package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.models.JogoTV;

import java.util.List;

public interface ProgramacaoTVService {
    List<JogoTV> extrairJogos();
}
