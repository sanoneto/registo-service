package com.aneto.registo_horas_service.planos.repository;

import java.util.*;
import com.aneto.registo_horas_service.planos.modelos.NutritionRevision;
import org.springframework.data.jpa.repository.*;

public interface NutritionRepository extends JpaRepository<NutritionRevision,UUID> {
    List<NutritionRevision> findByPlanIdOrderByVersionDesc(UUID planId);

    @Query(value="""
        select exists(select 1 from registos.nutrition_clearance
        where professional=:actor and verified_at<=current_timestamp
        and valid_until>current_timestamp and revoked_at is null)
        """,nativeQuery=true)
    boolean accredited(UUID actor);
}
