package com.aneto.registo_horas_service.planos.service;


import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.dto.TreinoDTO;

import java.util.List;

public interface ComprovativoAssinaturaPdfService {
    byte[] gerarComprovativoPdf(PlanoPagamentoDTO plano, List<TreinoDTO> treinos);
}