package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.exception.UltimoProprietarioException;
import com.aneto.registo_horas_service.faturas.modelos.Empresa;
import com.aneto.registo_horas_service.faturas.modelos.MembroEmpresa;
import com.aneto.registo_horas_service.faturas.repository.AuditoriaMembroRepository;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.repository.MembroEmpresaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.Optional;
import java.util.UUID;

import static com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa.*;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.GERIR_MEMBROS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmpresaServiceTest {
    @Mock EmpresaRepository empresas;
    @Mock MembroEmpresaRepository membros;
    @Mock AuditoriaMembroRepository auditoria;
    @InjectMocks EmpresaService service;

    private final UUID empresaId = UUID.randomUUID();
    private final UUID ator = UUID.randomUUID();
    private final UUID alvo = UUID.randomUUID();

    @Test
    void rejeitaAusenciaDeIdentidadeAntesDeConsultarARepositorio() {
        assertThrows(BadCredentialsException.class, () -> service.listarEmpresas(null));
        verifyNoInteractions(membros, empresas, auditoria);
    }

    @Test
    void utilizadorSemPertençaNaoPodeBloquearEmpresaNemAlterarMembros() {
        assertThrows(AccessDeniedException.class, () -> service.atribuirPapel(empresaId, ator, alvo, LEITOR));
        verifyNoInteractions(empresas, auditoria);
    }

    @Test
    void papelGlobalNaoInfluenciaAsPermissoesDaEmpresa() {
        var membro = new MembroEmpresa(mock(Empresa.class), ator, GESTOR);
        when(membros.findByEmpresaIdAndUserPublicId(empresaId, ator)).thenReturn(Optional.of(membro));

        assertFalse(GESTOR.permissoes().contains(GERIR_MEMBROS));
        assertThrows(AccessDeniedException.class, () -> service.listarMembros(empresaId, ator));
        verify(membros, never()).findByEmpresaIdOrderByUserPublicIdAsc(any());
    }

    @Test
    void impedeRevogacaoDoUltimoProprietario() {
        var empresa = mock(Empresa.class);
        var membro = new MembroEmpresa(empresa, ator, PROPRIETARIO);
        when(membros.existsByEmpresaIdAndUserPublicIdAndPapelAndAtivoTrue(empresaId, ator, PROPRIETARIO)).thenReturn(true);
        when(empresas.bloquearPorId(empresaId)).thenReturn(Optional.of(empresa));
        when(membros.findByEmpresaIdAndUserPublicId(empresaId, ator)).thenReturn(Optional.of(membro));
        when(membros.countByEmpresaIdAndPapelAndAtivoTrue(empresaId, PROPRIETARIO)).thenReturn(1L);

        assertThrows(UltimoProprietarioException.class, () -> service.revogarMembro(empresaId, ator, ator));
        assertTrue(membro.isAtivo());
        verifyNoInteractions(auditoria);
    }
}
