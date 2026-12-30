package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import jakarta.transaction.Transactional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlanoRepository extends JpaRepository<Plano, UUID> {

    List<Plano> findByNomeAlunoAndContaAssociadaTrueOrderByDataCreateDesc(String nomeAluno);
    interface SpecialistChoice {
        UUID getPublicId();
        String getUsername();
    }

    // A generic legacy grant is list-only. Only the sealed R13 batch can disclose names and training.
    String R13 = """
        FROM registos.legacy_plan_read r
        JOIN registos.planos p ON p.id=r.plan_id AND p.retirado_em IS NULL AND p.link=r.original_link AND p.especialista=r.original_name
        JOIN registos.plano_dados d ON d.link=p.link
        WHERE r.reader_id=:reader AND r.reader_kind='SPECIALIST' AND r.revoked_at IS NULL
          AND EXISTS (SELECT 1 FROM auth.tb_users s JOIN registos.personal_access a ON a.account_id=s.public_id
              WHERE s.public_id=r.reader_id AND s.enabled AND s.role='ESPECIALISTA' AND a.plan='PLANOS_TREINOS')
          AND r.recorded_by='R13-20261225-130323-041a6de9'
          AND p.cliente_id IS NULL AND p.aprovado_em IS NULL AND p.aprovado_por IS NULL
          AND (p.aluno_temp_id IS NULL OR (NOT p.conta_associada AND p.aluno_temp_id ~ '^[0-9a-f-]{36}$'))
          AND r.evidence=concat('R13 autovalidacao 0B45C86A135FE400E7CC2883237ED211D5A75872CC365D63908292AA81109A91 ',
              encode(sha256(convert_to(cast(to_jsonb(p) as text),'UTF8')),'hex'),' ',
              encode(sha256(convert_to(cast(to_jsonb(d) as text),'UTF8')),'hex'))
          AND NOT EXISTS (SELECT 1 FROM registos.planos other WHERE other.link=p.link AND other.id<>p.id)
        """;

    @Query(value="SELECT p.id " + R13 + " AND p.id IN (:ids)", nativeQuery=true)
    List<UUID> historicalIds(@Param("reader") UUID reader, @Param("ids") List<UUID> ids);

    @Query(value="""
        SELECT cast((
            SELECT jsonb_agg(jsonb_build_object('day',day.item->>'day','exercises',(
                SELECT jsonb_agg(jsonb_strip_nulls(jsonb_build_object(
                    'name',e.item->>'name','sets',e.item->>'sets','reps',e.item->>'reps',
                    'tempo',e.item->>'tempo','rest',e.item->>'rest','rpe',e.item->>'rpe',
                    'weight',e.item->>'weight','cargaAtual',e.item->>'cargaAtual',
                    'equipment',e.item->>'equipment','muscleGroup',e.item->>'muscleGroup'
                )) ORDER BY e.ord)
                FROM jsonb_array_elements(day.item->'exercises') WITH ORDINALITY AS e(item,ord)
            )) ORDER BY day.ord)
            FROM jsonb_array_elements(d.dados->'plan') WITH ORDINALITY AS day(item,ord)
        ) as text)
        """ + R13 + " AND p.id=:id", nativeQuery=true)
    Optional<String> historicalTraining(@Param("reader") UUID reader, @Param("id") UUID id);

    String ELIGIBLE = """
        FROM auth.tb_users s
        WHERE s.enabled AND s.role='ESPECIALISTA'
          AND EXISTS (SELECT 1 FROM registos.personal_access a
                      WHERE a.account_id=s.public_id AND a.plan='PLANOS_TREINOS')
        """;

    @Query(value="SELECT s.public_id AS \"publicId\", s.username AS username " + ELIGIBLE
            + " ORDER BY s.username", nativeQuery=true)
    List<SpecialistChoice> eligibleSpecialists();

    @Query(value="SELECT EXISTS (SELECT 1 " + ELIGIBLE + " AND s.public_id=:actor)", nativeQuery=true)
    boolean eligibleSpecialist(@Param("actor") UUID actor);

    // Exclusivamente pedidos de contas confirmadas, nunca rascunhos ou nomes históricos.
    String OPEN_REQUEST = """
        p.especialista='Sem Especialista' AND p.estado_pedido='PENDENTE'
        AND p.estado_plano='ATIVO' AND p.conta_associada AND p.aluno_temp_id IS NULL
        AND p.cliente_id IS NOT NULL AND p.nome_aluno=CAST(p.cliente_id AS text)
        AND p.aprovado_em IS NULL AND p.aprovado_por IS NULL
        AND (p.data_fim IS NULL OR p.data_fim>=CURRENT_DATE)
        AND EXISTS (SELECT 1 FROM auth.tb_users c WHERE c.public_id=p.cliente_id
                    AND c.enabled AND c.role IN ('USER','ESTAGIARIO'))
        """;

    @Query(value="SELECT p.id FROM registos.planos p WHERE " + OPEN_REQUEST
            + " ORDER BY p.data_create, p.id", nativeQuery=true)
    List<UUID> openRequests();

    // PostgreSQL bloqueia a linha e reavalia o predicado após uma escrita concorrente.
    @Modifying(clearAutomatically=true, flushAutomatically=true)
    @Query(value="UPDATE registos.planos p SET especialista=CAST(:actor AS text), versao=versao+1 "
            + " WHERE p.id=:id AND " + OPEN_REQUEST
            + " AND EXISTS (SELECT 1 " + ELIGIBLE + " AND s.public_id=:actor)", nativeQuery=true)
    int claimOpenRequest(@Param("id") UUID id, @Param("actor") UUID actor);

    interface AssociationClient {
        UUID getPublicId();
        String getUsername();
    }

    // No clinical information or assessment availability in the association picker.
    @Query(value = """
        SELECT u.public_id AS "publicId", u.username AS username
        FROM auth.tb_users u
        WHERE u.enabled AND u.role IN ('USER','ESTAGIARIO')
          AND u.public_id IS NOT NULL AND trim(u.username) <> ''
        ORDER BY lower(u.username), u.public_id
        """, nativeQuery = true)
    List<AssociationClient> associationClients();

    interface AssignedPractitioner {
        UUID getPublicId();
        String getUsername();
        boolean getInitialAssessmentAvailable();
    }

    @Query(value = """
            SELECT u.public_id AS "publicId", u.username AS username,
                   (NOT EXISTS (SELECT 1 FROM registos.training_session_observation o
                                WHERE o.subject = CAST(u.public_id AS text))
                    AND NOT EXISTS (SELECT 1 FROM registos.planos prior
                                    WHERE prior.nome_aluno = CAST(u.public_id AS text)
                                      AND prior.estado_pedido IN ('PENDENTE','FINALIZADO','FECHADO')
                                      AND NOT (
                                        prior.estado_pedido = 'PENDENTE'
                                        AND prior.especialista IS NOT DISTINCT FROM :specialist
                                        AND prior.conta_associada IS TRUE
                                        AND prior.data_fechado IS NULL
                                        AND prior.semana_ciclo IS NOT DISTINCT FROM 1
                                        AND NOT EXISTS (SELECT 1 FROM registos.training_workout_session ws
                                                        WHERE ws.plan_id = prior.id)
                                        AND EXISTS (SELECT 1 FROM registos.plano_dados doc
                                                    WHERE doc.link = prior.link
                                                      AND doc.dados ->> 'validationStatus' = 'VALIDACAO_TECNICA'
                                                      AND doc.dados ->> 'reviewRequiredForEdits' = 'true'
                                                      AND doc.dados #>> '{userProfile,prescriptionIntake,initialAssessment,professionalConfirmation}' = 'true')
                                      )))
                      AS "initialAssessmentAvailable"
            FROM auth.tb_users u
            LEFT JOIN LATERAL (
                SELECT p.especialista, p.conta_associada, bool_and(p.conta_associada IS TRUE AND p.especialista IS NOT DISTINCT FROM :specialist)
                    OVER (PARTITION BY p.data_update) AS same_specialist
                FROM registos.planos p
                WHERE p.cliente_id = u.public_id
                  AND p.estado_plano='ATIVO' AND p.estado_pedido='FINALIZADO'
                ORDER BY p.data_update DESC, p.id DESC LIMIT 1
            ) latest ON true
            WHERE u.enabled AND u.role IN ('USER','ESTAGIARIO')
              AND ((latest.same_specialist AND latest.conta_associada AND latest.especialista = :specialist)
                OR EXISTS (SELECT 1 FROM registos.training_prescription_assignment a
                  WHERE a.practitioner_id = u.public_id AND CAST(a.specialist_id AS text) = :specialist
                    AND a.granted_at <= CURRENT_TIMESTAMP AND a.revoked_at IS NULL))
            ORDER BY u.username
            """, nativeQuery = true)
    List<AssignedPractitioner> assignedPractitioners(@Param("specialist") String specialist);

    interface VerifiedSession {
        UUID getPublicId();
        String getUsername();
        String getRole();
    }

    @Query(value = """
            SELECT s.account_id AS "publicId", s.account_name AS username, s.account_role AS role
            FROM registos.lookup_training_session(:digest) s
            """, nativeQuery = true)
    List<VerifiedSession> findVerifiedSession(@Param("digest") String digest);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Plano p WHERE p.id = :id")
    Optional<Plano> findForUpdate(@Param("id") UUID id);

    @Query(value="""
        SELECT EXISTS (SELECT 1 FROM registos.plano_dados d
        WHERE d.link=:link AND d.dados->>'validationStatus'='AGUARDA_REVISAO'
        AND d.dados->'requestReturn' IS NOT NULL)
        """,nativeQuery=true)
    boolean awaitingClient(@Param("link") String link);


    @Query("SELECT p FROM Plano p WHERE (:nome IS NULL OR :nome = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nome, '%')))")
    Page<Plano> findByNomeCustom(@Param("nome") String nome, Pageable pageable);

    Optional<Plano> findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
            String nomeAluno,
            EstadoPlano estadoPlano,
            EstadoPedido estadoPedido
    );

    Page<Plano> findByNomeAlunoContainingIgnoreCase(String nomeAluno, Pageable pageable);

    List<Plano> findByNomeAlunoAndEstadoPlano(String username, EstadoPlano estadoPlano);

    @Query("SELECT p FROM Plano p WHERE (LOWER(p.especialista) = LOWER(:nome) " +
            "OR p.especialista IS NULL " +
            "OR p.especialista = '' " +
            "OR LOWER(p.especialista) = 'sem especialista') " +
            "AND (:nomeAluno IS NULL OR :nomeAluno = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nomeAluno, '%')))")
    Page<Plano> findForEspecialista(
            @Param("nome") String nome,
            @Param("nomeAluno") String nomeAluno,
            Pageable pageable
    );

    @Query("SELECT p FROM Plano p WHERE LOWER(p.nomeAluno) = LOWER(:nome)")
    Page<Plano> findForEstagiario(@Param("nome") String nome, Pageable pageable);

    @Modifying
    @Transactional
    @Query("UPDATE Plano p SET p.estadoPlano = com.aneto.registo_horas_service.planos.enums.EstadoPlano.INATIVO, " +
            "p.estadoPedido = com.aneto.registo_horas_service.planos.enums.EstadoPedido.FECHADO " +
            "WHERE LOWER(p.nomeAluno) = LOWER(:username) AND p.estadoPlano = com.aneto.registo_horas_service.planos.enums.EstadoPlano.ATIVO")
    void inativarPlanosAtivosPorAluno(@Param("username") String username);

    Page<Plano> findByNomeAlunoContainingIgnoreCaseAndEstadoPlano(
            String nomeAluno, EstadoPlano estadoPlano, Pageable pageable);

    Page<Plano> findByEstadoPlano(EstadoPlano estadoPlano, Pageable pageable);

    @Query("SELECT p FROM Plano p WHERE (LOWER(p.especialista) = LOWER(:nome) " +
            "OR p.especialista IS NULL " +
            "OR p.especialista = '' " +
            "OR LOWER(p.especialista) = 'sem especialista') " +
            "AND p.estadoPlano = :estadoPlano " +
            "AND (:nomeAluno IS NULL OR :nomeAluno = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nomeAluno, '%')))")
    Page<Plano> findForEspecialista(
            @Param("nome") String nome,
            @Param("estadoPlano") EstadoPlano estadoPlano,
            @Param("nomeAluno") String nomeAluno,
            Pageable pageable
    );

    @Query("SELECT p FROM Plano p WHERE LOWER(p.nomeAluno) = LOWER(:nome) AND p.estadoPlano = :estadoPlano")
    Page<Plano> findForEstagiario(
            @Param("nome") String nome,
            @Param("estadoPlano") EstadoPlano estadoPlano,
            Pageable pageable
    );

    Optional<Plano> findByAlunoTempIdAndEstadoPlanoAndEstadoPedido(
            String alunoTempId,
            EstadoPlano estadoPlano,
            EstadoPedido estadoPedido
    );

    @Modifying
    @Transactional
    @Query("UPDATE Plano p SET p.estadoPlano = com.aneto.registo_horas_service.planos.enums.EstadoPlano.INATIVO, " +
            "p.estadoPedido = com.aneto.registo_horas_service.planos.enums.EstadoPedido.FECHADO " +
            "WHERE p.alunoTempId = :alunoTempId AND p.estadoPlano = com.aneto.registo_horas_service.planos.enums.EstadoPlano.ATIVO")
    void inativarPlanosAtivosPorAlunoTempId(@Param("alunoTempId") String alunoTempId);


    @Query("""
    SELECT p FROM Plano p
    WHERE (
        (:nomeAluno IS NOT NULL AND :nomeAluno <> '' AND LOWER(p.nomeAluno) = LOWER(:nomeAluno))
        OR
        (:alunoTempId IS NOT NULL AND :alunoTempId <> '' AND p.alunoTempId = :alunoTempId)
    )
    AND (:estadoPlano IS NULL OR p.estadoPlano = :estadoPlano)
    """)
    Page<Plano> findForAluno(
            @Param("nomeAluno") String nomeAluno,
            @Param("alunoTempId") String alunoTempId,
            @Param("estadoPlano") EstadoPlano estadoPlano,
            Pageable pageable
    );
    @Query(value="SELECT username FROM auth.tb_users WHERE public_id=:id AND enabled AND role IN ('USER','ESTAGIARIO')", nativeQuery=true)
    Optional<String> clientName(@Param("id") UUID id);


    String LEGACY_READ = """
        EXISTS (SELECT r.planId FROM LegacyPlanRead r
            WHERE r.planId = p.id AND r.originalLink = p.link AND r.revokedAt IS NULL
              AND cast(r.readerId as string) = :principal
              AND ((r.readerKind = 'SPECIALIST' AND :specialist = true AND r.originalName = p.especialista)
                OR (r.readerKind = 'OWNER' AND cast(p.clienteId as string) = :principal AND p.contaAssociada = true AND r.originalName = p.nomeAluno)))
        """;

    @Query("SELECT count(p)>0 FROM Plano p WHERE p.id=:id AND " + LEGACY_READ)
    boolean legacyRead(@Param("id") UUID id, @Param("specialist") boolean specialist,
                       @Param("principal") String principal);

    @Query("""
            SELECT p FROM Plano p
            WHERE ((:specialist = true AND p.especialista = :principal)
                OR (:specialist = true
                    AND (p.alunoTempId IS NULL OR (p.contaAssociada = false AND p.clienteId IS NULL
                        AND function('regexp_like', p.alunoTempId, '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$') = true))
                    AND p.especialista <> 'Sem Especialista'
                    AND function('regexp_like', p.especialista, '^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$') = false
                    AND CAST(:nome AS string) IS NULL
                    AND EXISTS (SELECT r.planId FROM LegacyPlanRead r
                        WHERE r.planId=p.id AND r.readerKind='SPECIALIST' AND r.revokedAt IS NULL
                          AND cast(r.readerId AS string)=:principal
                          AND r.originalName=p.especialista AND r.originalLink=p.link))
                OR (:admin = false AND :specialist = false AND p.contaAssociada = true
                    AND cast(p.clienteId as string) = :principal))
            AND (CAST(:nome AS string) IS NULL OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', CAST(:nome AS string), '%')))
            AND (CAST(:estado AS string) IS NULL OR p.estadoPlano = :estado)
            AND (CAST(:pedido AS string) IS NULL OR p.estadoPedido = :pedido
              OR (:pedido = com.aneto.registo_horas_service.planos.enums.EstadoPedido.PENDENTE
              AND p.estadoPedido = com.aneto.registo_horas_service.planos.enums.EstadoPedido.A_PROCESSAR))
            """)
    Page<Plano> visiblePage(@Param("admin") boolean admin, @Param("specialist") boolean specialist,
                            @Param("principal") String principal, @Param("nome") String nome,
                            @Param("estado") EstadoPlano estado, @Param("pedido") EstadoPedido pedido, Pageable pageable);

    default Page<Plano> findVisiblePlans(boolean admin, boolean specialist, String principal,
                                        String nome, EstadoPlano estado, Pageable pageable) {
        return visiblePage(admin, specialist, principal, nome, estado, null, pageable);
    }
    interface DashboardRow {
        UUID getId();
        Boolean getRequestPending();
        String getRequestFeedback();
        String getCoach();
        String getPractitioner();
        String getClientUsername();
        String getProgram();
        String getFrequency();
        String getDuration();
        String getSource();
        String getPayment();
        String getAccess();
        String getUntilDate();
        String getRenewal();
    }

    // One projection per already-authorised page, never transfer clinical data or invoice identifiers.
    @Query(value = """
        SELECT p.id,u.username AS coach,student.username AS practitioner,client.username AS "clientUsername",d.dados->'userProfile'->>'protocol' AS program,
          (p.estado_pedido='PENDENTE' AND p.conta_associada AND p.aprovado_em IS NULL
            AND d.dados->>'validationStatus'='AGUARDA_REVISAO'
            AND d.dados->'userProfile'->>'studentUsername'=cast(p.cliente_id AS text)) AS "requestPending",
          CASE WHEN d.dados->'requestReturn'->>'client'=cast(p.cliente_id AS text)
            AND d.dados->'requestReturn'->>'specialist'=p.especialista
            THEN d.dados->'requestReturn'->>'feedback' END AS "requestFeedback",
          d.dados->'userProfile'->>'frequencyPerWeek' AS frequency,
          d.dados->'userProfile'->>'durationPerSession' AS duration,
          a.source,a.payment,a.access_state AS access,
          to_char(a.valid_until AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.MS"Z"') AS "untilDate",to_char(a.renew_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.MS"Z"') AS renewal
        FROM registos.planos p
        LEFT JOIN registos.plano_dados d ON d.link=p.link
        LEFT JOIN auth.tb_users client ON client.public_id=p.cliente_id AND p.conta_associada AND client.enabled AND client.role IN ('USER','ESTAGIARIO')
        LEFT JOIN auth.tb_users u ON cast(u.public_id AS text)=lower(p.especialista)
        LEFT JOIN auth.tb_users student ON p.conta_associada IS TRUE
            AND cast(student.public_id AS text)=lower(p.nome_aluno)
        LEFT JOIN registos.training_effective_access a ON a.plan_id=p.id
        WHERE p.retirado_em IS NULL AND p.id IN (:ids)
        """, nativeQuery=true)
    List<DashboardRow> dashboardRows(@Param("ids") List<UUID> ids);

    @Query(value="SELECT plan_id FROM billing.training_access",nativeQuery=true)
    java.util.Set<UUID> linkedPlans();

    @Query(value="SELECT CASE WHEN valid_until <= CURRENT_TIMESTAMP THEN 'EXPIRED' ELSE access_state END FROM registos.training_effective_access WHERE plan_id=:id",nativeQuery=true)
    Optional<String> accessState(@Param("id") UUID id);
    interface AccessNotice {
        UUID getPlanId();
        java.time.Instant getExpiry();
        int getDaysBefore();
    }

    @Query(value = """
        SELECT a.plan_id AS "planId", a.valid_until AS expiry,
          CASE WHEN a.access_state='EXPIRED' THEN 0
            ELSE cast(a.valid_until AT TIME ZONE 'Europe/Lisbon' AS date)
               - cast(current_timestamp AT TIME ZONE 'Europe/Lisbon' AS date) END AS "daysBefore"
        FROM billing.training_access a
        WHERE (a.access_state='EXPIRED' AND a.valid_until > current_timestamp - interval '26 hours')
           OR (a.access_state='ACTIVE' AND cast(a.valid_until AT TIME ZONE 'Europe/Lisbon' AS date)
              - cast(current_timestamp AT TIME ZONE 'Europe/Lisbon' AS date) IN (1,5))
        """,nativeQuery=true)
    List<AccessNotice> dueAccessNotices();

    @Modifying
    @Query(value = """
        INSERT INTO registos.training_access_notice(plan_id, valid_until, days_before)
        SELECT plan_id, valid_until, :days FROM billing.training_access
        WHERE plan_id=:id AND valid_until=:expiry
          AND access_state=CASE WHEN :days=0 THEN 'EXPIRED' ELSE 'ACTIVE' END
        ON CONFLICT DO NOTHING
        """,nativeQuery=true)
    int claimNotice(@Param("id") UUID id, @Param("expiry") java.time.Instant expiry, @Param("days") int days);

    @Query(value="SELECT username FROM auth.tb_users WHERE public_id=:id",nativeQuery=true)
    Optional<String> notificationUsername(@Param("id") UUID id);
}
