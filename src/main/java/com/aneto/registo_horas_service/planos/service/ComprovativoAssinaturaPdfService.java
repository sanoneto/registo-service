package com.aneto.registo_horas_service.planos.service;


import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.dto.RegistoTreinoDTO;

import java.util.List;

public interface ComprovativoAssinaturaPdfService {
    byte[] gerarComprovativoPdf(PlanoPagamentoDTO plano, List<RegistoTreinoDTO> treinos);
}