package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface CommercialPlanRepository extends Repository<Plano, UUID> {
    interface Row {
        UUID getId();
        String getUsername();
        String getSource();
        String getState();
        String getValidUntil();
    }

    // Match both the canonical owner and the identifier resolved by Billing.
    @Query(value = """
        SELECT p.id, u.username, a.source,
               CASE WHEN a.valid_until <= CURRENT_TIMESTAMP THEN 'EXPIRED'
                    ELSE coalesce(a.access_state, 'UNLINKED') END AS state,
               to_char(a.valid_until AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"') AS "validUntil"
        FROM registos.planos p
        JOIN auth.tb_users u ON u.public_id = p.cliente_id
        LEFT JOIN registos.training_effective_access a ON a.plan_id = p.id
        WHERE u.username = :username AND u.enabled AND u.role IN ('USER','ESTAGIARIO')
          AND p.conta_associada AND p.retirado_em IS NULL
          AND (p.nome_aluno = u.username OR (p.nome_aluno = cast(u.public_id AS text)
               AND NOT EXISTS (SELECT 1 FROM auth.tb_users other WHERE other.username = p.nome_aluno)))
        ORDER BY p.data_update DESC, p.id DESC
        """, nativeQuery = true)
    List<Row> findCommercialPlans(@Param("username") String username);
}
