package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.dto.BusinessInput;
import com.aneto.registo_horas_service.faturas.modelos.BusinessEntry;
import com.aneto.registo_horas_service.faturas.repository.WorkspaceRepository;
import com.aneto.registo_horas_service.faturas.repository.MembroEmpresaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.UUID;

import static com.aneto.registo_horas_service.faturas.modelos.BusinessEntry.Kind.*;
import static com.aneto.registo_horas_service.faturas.modelos.PapelEmpresa.*;

@Service
@RequiredArgsConstructor
public class BusinessService {
    private final WorkspaceRepository entries;
    private final MembroEmpresaRepository members;

    private void authorize(UUID company, UUID actor, boolean admin, boolean suite) {
        if (actor == null || members.findByEmpresaIdAndUserPublicId(company, actor)
                .filter(m -> m.isAtivo() && (m.getPapel() == PROPRIETARIO || m.getPapel() == GESTOR)).isEmpty()
                || (!admin && !entries.entitled(company, suite))) {
            throw new AccessDeniedException("Sem acesso à gestão desta empresa.");
        }
    }

    @Transactional(readOnly = true)
    public List<BusinessEntry> list(UUID company, UUID actor, boolean admin, boolean suite) {
        authorize(company, actor, admin, suite);
        return entries.findByEmpresaIdOrderByEntryDateDescIdAsc(company);
    }

    @Transactional
    public BusinessEntry create(UUID company, UUID actor, boolean admin, BusinessInput input) {
        authorize(company, actor, admin, false);
        var kind = input.kind();
        if (kind == MEMBER && (!members.existsByEmpresaIdAndUserPublicIdAndPapelAndAtivoTrue(company, actor, PROPRIETARIO)
                || input.memberId() == null || members
                .findByEmpresaIdAndUserPublicId(company, input.memberId()).filter(m -> m.isAtivo()).isEmpty()))
            throw invalid();
        boolean parent = kind == MEMBER;
        if ((kind == MEMBER) != (input.memberId() != null) || parent != (input.parentId() != null)
                || (parent && !entries.existsByEmpresaIdAndIdAndKind(company, input.parentId(), TEAM))

                || ((kind == EXPENSE) != (input.quantity() > 0))) throw invalid();
        try {
            return entries.saveAndFlush(new BusinessEntry(company, actor, kind, input.title().strip(),
                    input.date(), input.quantity(), input.parentId(), input.memberId()));
        } catch (org.springframework.dao.DataIntegrityViolationException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Verifica se o registo já existe.");
        }
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dados inválidos para esta empresa.");
    }
}
