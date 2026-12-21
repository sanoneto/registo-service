package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.dto.BusinessHours.*;
import com.aneto.registo_horas_service.registoHoras.models.BusinessProject;
import com.aneto.registo_horas_service.registoHoras.models.BusinessEntry;
import com.aneto.registo_horas_service.registoHoras.repository.BusinessRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class BusinessHoursService {
    private final BusinessRepository repository;

    public List<Company> visible(UUID actor) { return repository.visible(actor); }

    private String role(UUID actor, UUID company) {
        return visible(actor).stream().filter(c -> c.id().equals(company))
                .map(Company::role).findFirst().orElseThrow(() -> new AccessDeniedException("Empresa indisponível"));
    }

    private boolean financial(String role) {
        return Set.of("PROPRIETARIO","GESTOR").contains(role);
    }

    public Summary read(UUID actor, UUID company) {
        var role = role(actor,company);
        boolean finance = financial(role);
        Map<UUID,String> names = new HashMap<>();
        var projects = repository.projects(company).stream().map(p -> {
            names.put(p.getId(), p.getName());
            return new ProjectView(p.getId(),p.getName(),finance ? p.getClient() : null,
                    p.getBudget(),finance ? p.getRate() : null,finance ? p.getCost() : null,finance && p.isBillable());
        }).toList();
        var entries = repository.entries(company,actor,finance).stream()
                .map(e -> new EntryView(names.get(e.getProjectId()),e.getWorkDay(),
                        Duration.between(e.getStarted(),e.getFinished()).toMinutes())).toList();
        return new Summary(projects,entries,finance,finance || "OPERADOR".equals(role));
    }

    @Transactional
    public void project(UUID actor, UUID company, Project data) {
        if (!financial(role(actor,company))) throw new AccessDeniedException("Sem permissão financeira");
        repository.add(new BusinessProject(UUID.randomUUID(),company,data.name().strip(),data.client().strip(),
                data.budget(),data.rate(),data.cost(),data.billable()));
    }

    @Transactional
    public void log(UUID actor, UUID company, Entry data) {
        var role = role(actor,company);
        if (!financial(role) && !"OPERADOR".equals(role)) throw new AccessDeniedException("Sem permissão de escrita");
        if (repository.projects(company).stream().noneMatch(p -> p.getId().equals(data.projectId())))
            throw new AccessDeniedException("Projeto indisponível");
        if (!data.end().isAfter(data.start()) || data.start().getSecond()!=0 || data.end().getSecond()!=0
                || data.start().getNano()!=0 || data.end().getNano()!=0)
            throw new IllegalArgumentException("Intervalo inválido");
        repository.add(new BusinessEntry(UUID.randomUUID(),company,data.projectId(),actor,data.day(),data.start(),data.end()));
    }
}
