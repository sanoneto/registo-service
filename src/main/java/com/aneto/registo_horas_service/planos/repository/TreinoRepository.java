package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.Treino;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TreinoRepository extends JpaRepository<Treino, Long> {
    interface Membership {
        String getMemberNumber();
        java.util.UUID getPublicId();
        String getAccountRole();
    }

    @Query(value = """
            SELECT CASE WHEN EXISTS (
                SELECT 1 FROM auth.tb_users other WHERE other.numero_socio = u.numero_socio AND other.id <> u.id
              ) THEN NULL ELSE u.numero_socio END AS "memberNumber", u.role AS "accountRole", u.public_id AS "publicId"
            FROM auth.tb_users u
            WHERE u.enabled = true
              AND (CAST(u.public_id AS varchar) = :principal OR (u.username = :principal AND u.username = :verifiedName))
            """, nativeQuery = true)
    List<Membership> activeMembership(@Param("principal") String principal, @Param("verifiedName") String verifiedName);

    @Query("""
            SELECT t FROM Treino t LEFT JOIN t.planoPagamento p WHERE t.noSocio IN :members
              AND (p IS NULL OR p.noSocio = t.noSocio)
              AND (lower(t.noSocio) LIKE lower(concat('%', :term, '%'))
                OR lower(p.nomeSocio) LIKE lower(concat('%', :term, '%')))
            """)
    Page<Treino> findOwned(@Param("members") java.util.Collection<String> members, @Param("term") String term, Pageable page);

    @Query("SELECT COALESCE(SUM(CASE WHEN t.aulasFeitas > 0 THEN t.aulasFeitas ELSE 1 END), 0) FROM Treino t WHERE t.planoPagamento.id = :id")
    long sumUsedLessons(@Param("id") Long id);

    boolean existsByNoSocioAndDataAndHora(String member, java.time.LocalDate data, String hora);

    @Query(value = """
            SELECT u.email FROM auth.tb_users u WHERE u.enabled AND u.numero_socio = :member
              AND NOT EXISTS (SELECT 1 FROM auth.tb_users other
                               WHERE other.numero_socio = u.numero_socio AND other.id <> u.id)
            """, nativeQuery = true)
    Optional<String> verifiedMemberEmail(@Param("member") String member);

    List<Treino> findByPlanoPagamentoIdAndNoSocioOrderByIdAsc(Long planoPagamentoId, String noSocio);

    Page<Treino> findByNoSocioContainingIgnoreCaseOrPlanoPagamentoNomeSocioContainingIgnoreCase(
            String noSocio, String nomeSocio, Pageable pageable);

    // Fallback direto na tabela auth.tb_users caso o emailSocio não tenha sido preenchido no plano
    @Query(value = "SELECT u.email FROM auth.tb_users u WHERE u.numero_socio = :noSocio OR u.username = :noSocio LIMIT 1", nativeQuery = true)
    Optional<String> findEmailByNoSocioInAuth(@Param("noSocio") String noSocio);
}
