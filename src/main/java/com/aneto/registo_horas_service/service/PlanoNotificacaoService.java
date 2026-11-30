package com.aneto.registo_horas_service.service;

import com.aneto.registo_horas_service.models.Plano;

public interface PlanoNotificacaoService {

    void notificarPlanoFechado(Plano plano);

    void notificarPlanoPrestesATerminar(Plano plano, long diasRestantes);
}