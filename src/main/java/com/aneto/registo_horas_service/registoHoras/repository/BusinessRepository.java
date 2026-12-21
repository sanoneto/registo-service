package com.aneto.registo_horas_service.registoHoras.repository;

import com.aneto.registo_horas_service.registoHoras.dto.BusinessHours.Company;
import com.aneto.registo_horas_service.registoHoras.models.BusinessProject;
import com.aneto.registo_horas_service.registoHoras.models.BusinessEntry;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
@RequiredArgsConstructor
public class BusinessRepository {
    private final EntityManager em;

    // V23 belongs to Faturas. Before it is provisioned, only personal work is available.
    public List<Company> visible(UUID actor) {
        if (!Boolean.TRUE.equals(em.createNativeQuery("""
            SELECT to_regclass('registos.faturas_membro') IS NOT NULL
               AND to_regclass('registos.faturas_empresa') IS NOT NULL
            """).getSingleResult())) return List.of();
        List<?> rows = em.createNativeQuery("""
            SELECT e.id, e.denominacao, m.papel
            FROM registos.faturas_membro m JOIN registos.faturas_empresa e ON e.id=m.empresa_id
            WHERE m.user_public_id=:actor AND m.ativo
            ORDER BY e.denominacao,e.id
            """).setParameter("actor",actor).getResultList();
        return rows.stream().map(Object[].class::cast)
                .map(r -> new Company((UUID)r[0],(String)r[1],(String)r[2])).toList();
    }

    public List<BusinessProject> projects(UUID company) {
        return em.createQuery("from BusinessProject p where p.companyId=:company order by p.name", BusinessProject.class)
                .setParameter("company",company).getResultList();
    }

    public List<BusinessEntry> entries(UUID company, UUID actor, boolean manager) {
        return em.createQuery("""
            from BusinessEntry e where e.companyId=:company and (:manager=true or e.authorId=:actor)
            order by e.workDay desc
            """, BusinessEntry.class).setParameter("company",company).setParameter("actor",actor)
                .setParameter("manager",manager).getResultList();
    }

    public void add(BusinessProject project) { em.persist(project); em.flush(); }
    public void add(BusinessEntry entry) { em.persist(entry); em.flush(); }
}
