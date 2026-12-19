package com.aneto.registo_horas_service.planos.repository;
import com.aneto.registo_horas_service.planos.modelos.CatalogEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;

public interface CatalogEventRepository extends JpaRepository<CatalogEvent,Long>{
    List<CatalogEvent> findByEnvironmentOrderByIdDesc(String environment,Pageable page);
    List<CatalogEvent> findByEnvironmentAndKindOrderByIdDesc(String environment,String kind);
    @org.springframework.data.jpa.repository.Query(value="""
      select g->>'key' as code, count(distinct e.subject) as affected,
       (jsonb_agg(g order by e.id desc)->0)::text as sample
      from registos.training_catalog_event e
      cross join lateral jsonb_array_elements(e.payload->'gaps') g
      where e.environment=:env and e.kind in ('GENERATED','REFUSED')
      group by g->>'key' order by affected desc,code
      """,nativeQuery=true)
    List<Gap> gaps(@org.springframework.data.repository.query.Param("env") String env);
    interface Gap {String getCode(); long getAffected(); String getSample();}
}
