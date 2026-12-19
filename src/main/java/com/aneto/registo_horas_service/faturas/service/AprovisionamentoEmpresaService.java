package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.dto.CriarEmpresaRequest;
import com.aneto.registo_horas_service.faturas.dto.EmpresaResponse;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.AuditoriaMembro;
import com.aneto.registo_horas_service.faturas.modelos.AuditoriaAprovisionamento;
import com.aneto.registo_horas_service.faturas.modelos.Empresa;
import com.aneto.registo_horas_service.faturas.modelos.MembroEmpresa;
import com.aneto.registo_horas_service.faturas.repository.AuditoriaMembroRepository;
import com.aneto.registo_horas_service.faturas.repository.AuditoriaAprovisionamentoRepository;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.repository.MembroEmpresaRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa.PROPRIETARIO;

@Service
public class AprovisionamentoEmpresaService {
    private final EmpresaRepository empresas;
    private final MembroEmpresaRepository membros;
    private final AuditoriaMembroRepository auditoria;
    private final AuditoriaAprovisionamentoRepository autorizacoes;
    private final Set<UUID> contasAutorizadas;

    public AprovisionamentoEmpresaService(EmpresaRepository empresas, MembroEmpresaRepository membros,
                                         AuditoriaMembroRepository auditoria,
                                         AuditoriaAprovisionamentoRepository autorizacoes,
                                         @Value("${faturas.provisionamento.contas:}") String contas) {
        this.empresas = empresas;
        this.membros = membros;
        this.auditoria = auditoria;
        this.autorizacoes = autorizacoes;
        this.contasAutorizadas = Arrays.stream(contas.split(","))
                .map(String::strip)
                .filter(conta -> !conta.isEmpty())
                .map(UUID::fromString)
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean permitido(UUID ator) {
        return ator != null && autorizacoes.findFirstByUtilizadorIdOrderByIdDesc(ator)
                .map(AuditoriaAprovisionamento::isPermitido)
                .orElseGet(() -> contasAutorizadas.contains(ator));
    }

    public boolean consultarAutorizacao(UUID conta) {
        exigirConta(conta);
        return permitido(conta);
    }

    @Transactional
    public boolean alterarAutorizacao(UUID ator, UUID conta, boolean permitir) {
        exigirConta(conta);
        autorizacoes.bloquearConta(conta);
        boolean anterior = permitido(conta);
        if (anterior != permitir) {
            autorizacoes.save(new AuditoriaAprovisionamento(conta, ator, anterior, permitir));
        }
        return permitir;
    }

    private void exigirConta(UUID conta) {
        if (!autorizacoes.existeConta(conta)) {
            throw new FaturaPedidoException(HttpStatus.NOT_FOUND, "CONTA_INEXISTENTE", "Conta ProAct inexistente.");
        }
    }

    @Transactional
    public EmpresaResponse criar(UUID ator, CriarEmpresaRequest pedido) {
        if (ator == null) {
            throw new AccessDeniedException("A conta não está autorizada a criar empresas.");
        }
        autorizacoes.bloquearConta(ator);
        if (!permitido(ator)) {
            throw new AccessDeniedException("A conta não está autorizada a criar empresas.");
        }

        Empresa empresa = new Empresa(pedido.denominacao().strip(), pedido.nif());
        try {
            empresa = empresas.saveAndFlush(empresa);
        } catch (DataIntegrityViolationException erro) {
            for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
                if (causa instanceof ConstraintViolationException violacao
                        && "faturas_empresa_nif_key".equals(violacao.getConstraintName())) {
                    throw new FaturaPedidoException(HttpStatus.CONFLICT, "NIF_INDISPONIVEL",
                            "Não foi possível registar a empresa com este NIF.");
                }
            }
            throw erro;
        }
        membros.saveAndFlush(new MembroEmpresa(empresa, ator, PROPRIETARIO));
        auditoria.save(new AuditoriaMembro(empresa.getId(), ator, ator, null, PROPRIETARIO));

        return new EmpresaResponse(empresa.getId(), empresa.getDenominacao(), empresa.getNif(),
                PROPRIETARIO, PROPRIETARIO.permissoes());
    }
}
