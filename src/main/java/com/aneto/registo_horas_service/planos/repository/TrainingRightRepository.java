package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.Plano;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrainingRightRepository extends Repository<Plano, UUID> {
    interface Balance {
        UUID getPlanId();
        int getRemaining();
        int getUsed();
    }

    @Query(value="""
        SELECT count(*) FROM registos.training_acquisition a
        WHERE a.client_id=:client AND a.bound_plan IS NULL
          AND NOT EXISTS (SELECT 1 FROM registos.training_right r
                          WHERE r.source=a.source AND r.acquisition=a.acquisition)
        """,nativeQuery=true)
    long available(UUID client);

    @Query(value="""
        SELECT r.plan_id AS "planId",r.used AS used,r.generation_limit-r.used AS remaining
        FROM registos.training_right r JOIN registos.planos p ON p.id=r.plan_id AND p.cliente_id=r.client_id
        JOIN registos.training_acquisition a ON a.client_id=r.client_id AND a.acquisition=r.acquisition AND a.source=r.source
        JOIN registos.training_effective_access e ON e.plan_id=p.id
        WHERE r.client_id=:client AND p.conta_associada AND p.estado_plano='ATIVO'
          AND (p.data_fim IS NULL OR p.data_fim>=CURRENT_DATE)
          AND (a.bound_plan IS NULL OR a.bound_plan=p.id) AND e.access_state='ACTIVE'
          AND (e.valid_until IS NULL OR e.valid_until>now()) ORDER BY p.id
        """,nativeQuery=true)
    List<Balance> balances(UUID client);

    @Modifying
    @Query(value="""
        INSERT INTO registos.training_command(actor,command_id,client_id,fingerprint)
        VALUES(:actor,:command,:client,:fingerprint) ON CONFLICT DO NOTHING
        """,nativeQuery=true)
    int start(UUID actor, UUID command, UUID client, String fingerprint);

    @Query(value="""
        SELECT plan_id FROM registos.training_command
        WHERE actor=:actor AND command_id=:command AND client_id=:client AND fingerprint=:fingerprint
        """,nativeQuery=true)
    Optional<UUID> replay(UUID actor, UUID command, UUID client, String fingerprint);

    @Modifying(flushAutomatically=true)
    @Query(value="""
        UPDATE registos.training_command SET plan_id=:plan WHERE actor=:actor AND command_id=:command
        """,nativeQuery=true)
    int complete(UUID actor, UUID command, UUID plan);

    @Modifying(flushAutomatically=true)
    @Query(value="""
        UPDATE registos.training_right r SET used=used+1
        WHERE client_id=:client AND plan_id=:plan AND used<generation_limit
          AND EXISTS (SELECT 1 FROM registos.training_acquisition a WHERE a.source=r.source
             AND a.acquisition=r.acquisition AND a.client_id=r.client_id AND (a.bound_plan IS NULL OR a.bound_plan=r.plan_id))
        """,nativeQuery=true)
    int debit(UUID client, UUID plan);

    @Modifying
    @Query(value="""
        INSERT INTO registos.training_previous_version(client_id,plan_id,command_id,actor,plan_record,content)
        SELECT p.cliente_id,p.id,:command,:actor,to_jsonb(p),d.dados
        FROM registos.planos p JOIN registos.plano_dados d ON d.link=p.link
        WHERE p.id=:plan AND p.cliente_id=:client
        """,nativeQuery=true)
    int archive(UUID client, UUID plan, UUID actor, UUID command);

    @Modifying(flushAutomatically=true)
    @Query(value="""
        INSERT INTO registos.training_previous_version(client_id,plan_id,command_id,actor,plan_record,content)
        SELECT p.cliente_id,p.id,:version,:actor,
               to_jsonb(p) || jsonb_build_object('generation_command',cast(:command as text)),d.dados
        FROM registos.planos p JOIN registos.plano_dados d ON d.link=p.link
        WHERE p.id=:plan AND p.cliente_id=:client AND p.conta_associada
          AND p.aprovado_em IS NULL AND (to_jsonb(p)->>'aprovado_por') IS NULL
          AND jsonb_typeof(d.dados->'deterministicPrescription'->'plan'->'sessions')='array'
          AND jsonb_array_length(d.dados->'deterministicPrescription'->'plan'->'sessions')>0
          AND d.dados->>'clinicalReview' IS NULL
        """,nativeQuery=true)
    int snapshotGeneration(UUID client, UUID plan, UUID actor, UUID version, UUID command);

    @Modifying
    @Query(value="""
        INSERT INTO registos.training_plan_limits(cliente_id,max_active,max_monthly,regenerations)
        SELECT public_id,:active,:monthly,:extra FROM auth.tb_users
        WHERE public_id=:client AND role IN ('USER','ESTAGIARIO')
        ON CONFLICT(cliente_id) DO UPDATE SET max_active=excluded.max_active,
            max_monthly=excluded.max_monthly,regenerations=excluded.regenerations
        """,nativeQuery=true)
    int configure(UUID client, Integer active, Integer monthly, int extra);
}
