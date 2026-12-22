package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.dto.EmpresaResponse;
import com.aneto.registo_horas_service.faturas.dto.MembroEmpresaResponse;
import com.aneto.registo_horas_service.faturas.exception.UltimoProprietarioException;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.AuditoriaMembroRepository;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.repository.MembroEmpresaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa.PROPRIETARIO;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.GERIR_MEMBROS;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EmpresaService {
    private final EmpresaRepository empresas;
    private final MembroEmpresaRepository membros;
    private final AuditoriaMembroRepository auditoria;
    @Value("${faturas.subscricoes.enabled:false}")
    private boolean exigirSubscricao;

    public List<EmpresaResponse> listarEmpresas(UUID ator) {
        exigirIdentidade(ator);
        return membros.findByUserPublicIdAndAtivoTrueOrderByEmpresaDenominacaoAscEmpresaIdAsc(ator)
                .stream().map(this::empresaResponse).toList();
    }

    public EmpresaResponse consultarEmpresa(UUID empresaId, UUID ator) {
        return empresaResponse(exigirPermissao(empresaId, ator, PermissaoEmpresa.CONSULTAR));
    }

    public List<MembroEmpresaResponse> listarMembros(UUID empresaId, UUID ator) {
        exigirPermissao(empresaId, ator, GERIR_MEMBROS);
        return membros.findByEmpresaIdOrderByUserPublicIdAsc(empresaId)
                .stream().map(EmpresaService::membroResponse).toList();
    }

    @Transactional
    public MembroEmpresaResponse atribuirPapel(UUID empresaId, UUID ator, UUID alvo, PapelEmpresa papel) {
        Empresa empresa = bloquearGestaoDeMembros(empresaId, ator);
        var existente = membros.findByEmpresaIdAndUserPublicId(empresaId, alvo);
        if (existente.isEmpty()) {
            var novo = membros.save(new MembroEmpresa(empresa, alvo, papel));
            registarAlteracao(empresaId, ator, alvo, null, papel);
            return membroResponse(novo);
        }

        MembroEmpresa membro = existente.get();
        PapelEmpresa anterior = membro.isAtivo() ? membro.getPapel() : null;
        if (anterior != papel) {
            protegerUltimoProprietario(empresaId, anterior, papel);
            membro.atribuirPapel(papel);
            registarAlteracao(empresaId, ator, alvo, anterior, papel);
        }
        return membroResponse(membro);
    }

    @Transactional
    public void revogarMembro(UUID empresaId, UUID ator, UUID alvo) {
        bloquearGestaoDeMembros(empresaId, ator);
        var membro = membros.findByEmpresaIdAndUserPublicId(empresaId, alvo).filter(MembroEmpresa::isAtivo);
        if (membro.isEmpty()) {
            return;
        }

        MembroEmpresa ativo = membro.get();
        PapelEmpresa anterior = ativo.getPapel();
        protegerUltimoProprietario(empresaId, anterior, null);
        ativo.revogar();
        registarAlteracao(empresaId, ator, alvo, anterior, null);
    }

    public void autorizar(UUID empresaId, UUID ator, PermissaoEmpresa permissao) {
        exigirPermissao(empresaId, ator, permissao);
    }

    private MembroEmpresa exigirPermissao(UUID empresaId, UUID ator, PermissaoEmpresa permissao) {
        exigirIdentidade(ator);
        var membro = membros.findByEmpresaIdAndUserPublicId(empresaId, ator)
                .filter(MembroEmpresa::isAtivo)
                .filter(vinculo -> vinculo.getPapel().permissoes().contains(permissao))
                .orElseThrow(EmpresaService::acessoNegado);
        if (permissao != GERIR_MEMBROS && exigeSubscricao(empresaId)) {
            throw new AccessDeniedException("A empresa precisa de uma subscrição fiscal ativa.");
        }
        return membro;
    }

    private Empresa bloquearGestaoDeMembros(UUID empresaId, UUID ator) {
        exigirIdentidade(ator);
        if (!membros.existsByEmpresaIdAndUserPublicIdAndPapelAndAtivoTrue(empresaId, ator, PROPRIETARIO)) {
            throw acessoNegado();
        }
        Empresa empresa = empresas.bloquearPorId(empresaId).orElseThrow(EmpresaService::acessoNegado);
        exigirPermissao(empresaId, ator, GERIR_MEMBROS);
        return empresa;
    }

    private void protegerUltimoProprietario(UUID empresaId, PapelEmpresa anterior, PapelEmpresa atual) {
        if (anterior == PROPRIETARIO && atual != PROPRIETARIO
                && membros.countByEmpresaIdAndPapelAndAtivoTrue(empresaId, PROPRIETARIO) <= 1) {
            throw new UltimoProprietarioException();
        }
    }

    private void registarAlteracao(UUID empresaId, UUID ator, UUID alvo, PapelEmpresa anterior, PapelEmpresa atual) {
        auditoria.save(new AuditoriaMembro(empresaId, ator, alvo, anterior, atual));
    }

    private static void exigirIdentidade(UUID ator) {
        if (ator == null) {
            throw new BadCredentialsException("Identidade da conta em falta.");
        }
    }

    private static AccessDeniedException acessoNegado() {
        return new AccessDeniedException("Acesso à empresa recusado.");
    }

    private EmpresaResponse empresaResponse(MembroEmpresa membro) {
        Empresa empresa = membro.getEmpresa();
        PapelEmpresa papel = membro.getPapel();
        return new EmpresaResponse(empresa.getId(), empresa.getDenominacao(), empresa.getNif(), papel, papel.permissoes(),
                exigeSubscricao(empresa.getId()));
    }

    private boolean exigeSubscricao(UUID empresaId) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean admin = auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return exigirSubscricao && !admin && !empresas.temAcessoFiscal(empresaId);
    }

    private static MembroEmpresaResponse membroResponse(MembroEmpresa membro) {
        return new MembroEmpresaResponse(membro.getUserPublicId(), membro.getPapel(), membro.isAtivo());
    }
}
