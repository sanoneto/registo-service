package com.aneto.registo_horas_service.planos.service;


import com.aneto.registo_horas_service.planos.modelos.Plano;

public interface PlanoNotificacaoService {

    void notificarAcessoExpirado(Plano plano);

    void notificarPlanoFechado(Plano plano);

    void notificarPlanoPrestesATerminar(Plano plano, long diasRestantes);
}