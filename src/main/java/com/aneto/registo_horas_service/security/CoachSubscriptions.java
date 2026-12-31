package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.Set;
import java.util.UUID;

/** Read-only projection. Neither a balance nor an unrelated purchase unlocks Coach. */
interface CoachSubscriptions extends Repository<Plano, UUID> {
    @Query(value = """
        SELECT DISTINCT p.id
        FROM registos.planos p
        JOIN registos.training_right r ON r.plan_id=p.id AND r.client_id=p.cliente_id
        JOIN registos.training_acquisition a ON a.client_id=r.client_id AND a.source=r.source
             AND a.acquisition=r.acquisition AND (a.bound_plan IS NULL OR a.bound_plan=p.id)
        JOIN registos.training_effective_access e ON e.plan_id=p.id AND e.source=r.source
        JOIN billing.tb_subscriptions s ON s.user_public_id=r.client_id
             AND coalesce(nullif(s.stripe_subscription_id,''),'local-'||s.id)=r.acquisition
        WHERE p.cliente_id=:owner AND r.source='SUBSCRIPTION'
          AND s.plan_code=:product AND s.status='ACTIVE' AND s.current_period_end>clock_timestamp()
          AND a.expires>clock_timestamp() AND e.access_state='ACTIVE'
          AND (e.valid_until IS NULL OR e.valid_until>clock_timestamp())
          AND p.retirado_em IS NULL AND p.conta_associada AND p.estado_plano='ATIVO'
          AND p.estado_pedido='FINALIZADO' AND p.aprovado_em<=clock_timestamp()
          AND p.aprovado_por<>p.cliente_id AND p.especialista=p.aprovado_por::text
          AND p.data_inicio<=(clock_timestamp() AT TIME ZONE 'Europe/Lisbon')::date
          AND (p.data_fim IS NULL OR p.data_fim>=(clock_timestamp() AT TIME ZONE 'Europe/Lisbon')::date)
        """, nativeQuery=true)
    Set<UUID> plans(@Param("owner") UUID owner, @Param("product") String product);
}
