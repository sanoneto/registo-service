package com.aneto.registo_horas_service.planos.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanoResponseDTO implements Serializable {
    private com.aneto.registo_horas_service.planos.service.PlanLifecycleService.Decision lifecycle;
    private String id;
    private String nomeAluno;
    private String nomePraticante;
    private String clienteUsername;
    private java.util.UUID clienteId;
    private java.util.UUID aprovadoPor;
    private java.time.Instant aprovadoEm;
    private boolean disponivel;
    private boolean responsavel;
    private boolean requestPending;
    private String requestFeedback;
    private boolean consultaHistorica;
    private String objetivo;
    private String especialista;
    private String nomeEspecialista;
    private String programa;
    private String frequencia;
    private String duracaoSessao;
    private String origemAcesso;
    private String pagamento;
    private String acesso;
    private String validadeComercial;
    private String renovacao;
    private String estadoPlano;
    private String estadoPedido;
    private String link;
    private String dataCreate;
    private String dataUpdate;
    private String recommended;

    private int semanaCiclo;
    private boolean deload;

    private boolean contaAssociada;
    private String alunoTempId;

    private String erroMensagem;

    private String dataInicio;
    private String dataFim;
    private String dataFechado;
    private Long diasRestantes;
    private boolean prestesATerminar;
}
