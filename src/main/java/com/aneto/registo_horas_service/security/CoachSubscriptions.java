package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.Set;
import java.util.UUID;

/** Read-only projection. Neither a balance nor an unrelated purchase unlocks Coach. */
interface CoachSubscriptions extends Repository<Plano, UUID> {
    @Query(value = "SELECT * FROM coach_local.eligible_plans(:owner,:product)", nativeQuery=true)
    Set<UUID> plans(@Param("owner") UUID owner, @Param("product") String product);
}
