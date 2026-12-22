package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.repository.*;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.dto.BusinessInput;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessServiceTest {
    private final WorkspaceRepository entries = mock(WorkspaceRepository.class);
    private final MembroEmpresaRepository members = mock(MembroEmpresaRepository.class);
    private final BusinessService service = new BusinessService(entries,members);
    private final UUID company = UUID.randomUUID(), user = UUID.randomUUID();

    @Test void adminSkipsBillingButNotCompanyPermissions() {
        assertThrows(AccessDeniedException.class, () -> service.list(company,user,true,true));
        var member = mock(MembroEmpresa.class);
        when(member.isAtivo()).thenReturn(true);
        when(member.getPapel()).thenReturn(PapelEmpresa.PROPRIETARIO);
        when(members.findByEmpresaIdAndUserPublicId(company,user)).thenReturn(Optional.of(member));
        assertThrows(AccessDeniedException.class, () -> service.list(company,user,false,false));
        service.list(company,user,true,true);
        verify(entries).findByEmpresaIdOrderByEntryDateDescIdAsc(company);
    }

    @Test void rejectsMemberFromAnotherCompany() {
        var member = mock(MembroEmpresa.class);
        when(member.isAtivo()).thenReturn(true);
        when(member.getPapel()).thenReturn(PapelEmpresa.PROPRIETARIO);
        when(members.findByEmpresaIdAndUserPublicId(company,user)).thenReturn(Optional.of(member));
        when(members.existsByEmpresaIdAndUserPublicIdAndPapelAndAtivoTrue(company,user,PapelEmpresa.PROPRIETARIO)).thenReturn(true);
        when(entries.entitled(company,false)).thenReturn(true);
        var input = new BusinessInput(BusinessEntry.Kind.MEMBER,"Test",LocalDate.of(2026,1,1),0,UUID.randomUUID(),UUID.randomUUID());
        assertThrows(ResponseStatusException.class, () -> service.create(company,user,false,input));
        verify(entries,never()).saveAndFlush(any());
    }
}
