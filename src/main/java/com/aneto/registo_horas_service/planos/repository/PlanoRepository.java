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
    interface VerifiedSession {
        UUID getPublicId();
        String getUsername();
        String getRole();
        java.time.LocalDate getAccountChangedOn();
    }

    @Query(value = """
            SELECT u.public_id AS "publicId", u.username AS username, u.role AS role,
                   CAST(u.updated_at AS date) AS "accountChangedOn"
            FROM security.jwt_token_users t JOIN auth.tb_users u ON u.id = t.users_id
            WHERE NOT t.revoked AND t.expires_at > CURRENT_TIMESTAMP AND u.enabled
              AND encode(sha256(convert_to(t.token, 'UTF8')), 'hex') = :digest
            LIMIT 2
            """, nativeQuery = true)
    List<VerifiedSession> findVerifiedSession(@Param("digest") String digest);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Plano p WHERE p.id = :id")
    Optional<Plano> findForUpdate(@Param("id") UUID id);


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
    @Query("""
            SELECT p FROM Plano p
            WHERE (:admin = true
                OR (:specialist = true AND (p.especialista = :principal OR (p.especialista = :username AND p.dataCreate > :changedOn)))
                OR (p.contaAssociada = true AND (p.nomeAluno = :principal OR (p.nomeAluno = :username AND p.dataCreate > :changedOn))))
            AND (CAST(:nome AS string) IS NULL OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', CAST(:nome AS string), '%')))
            AND (CAST(:estado AS string) IS NULL OR p.estadoPlano = :estado)
            """)
    Page<Plano> findVisiblePlans(@Param("admin") boolean admin, @Param("specialist") boolean specialist,
                                 @Param("principal") String principal, @Param("username") String username,
                                 @Param("changedOn") java.time.LocalDate changedOn, @Param("nome") String nome,
                                 @Param("estado") EstadoPlano estado, Pageable pageable);
}
