package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface LegacyTrainingDelegationRepository extends JpaRepository<LegacyTrainingDelegation, Long> {
    @Query(value = """
            SELECT u.numero_socio FROM registos.legacy_training_delegation d
            JOIN auth.tb_users u ON u.public_id = d.practitioner_id
            WHERE d.professional_id = :professional AND d.operation = :operation
              AND d.revoked_at IS NULL AND u.enabled AND u.numero_socio IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM auth.tb_users other
                               WHERE other.numero_socio = u.numero_socio AND other.id <> u.id)
            """, nativeQuery = true)
    List<String> members(@Param("professional") UUID professional, @Param("operation") String operation);

    @Query(value = """
            SELECT d.id FROM registos.legacy_training_delegation d
            JOIN auth.tb_users u ON u.public_id = d.practitioner_id
            WHERE d.professional_id = :professional AND d.operation = :operation
              AND d.revoked_at IS NULL AND u.enabled AND u.numero_socio = :member
              AND NOT EXISTS (SELECT 1 FROM auth.tb_users other
                               WHERE other.numero_socio = u.numero_socio AND other.id <> u.id)
            FOR SHARE OF d
            """, nativeQuery = true)
    List<Long> lockPermission(@Param("professional") UUID professional, @Param("operation") String operation,
                              @Param("member") String member);

    @Modifying
    @Query(value = """
            INSERT INTO registos.legacy_training_write_guard(member_number) VALUES (:member)
            ON CONFLICT (member_number) DO NOTHING
            """, nativeQuery = true)
    void prepareGuard(@Param("member") String member);

    @Query(value = """
            SELECT member_number FROM registos.legacy_training_write_guard
            WHERE member_number = :member FOR UPDATE
            """, nativeQuery = true)
    String lockMember(@Param("member") String member);

    @Modifying
    @Query(value = """
            INSERT INTO registos.legacy_training_purchase_replay(request_key, fingerprint) VALUES (:key, :fingerprint)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int reservePurchase(@Param("key") UUID key, @Param("fingerprint") String fingerprint);

    @Query(value = """
            SELECT fingerprint FROM registos.legacy_training_purchase_replay WHERE request_key = :key
            """, nativeQuery = true)
    String purchaseFingerprint(@Param("key") UUID key);

    interface Review {
        UUID getProfessional();
        UUID getPractitioner();
        String getOperation();
        java.time.Instant getRevokedAt();
        boolean getEligible();
    }

    @Query(value = """
            SELECT d.professional_id AS professional, d.practitioner_id AS practitioner, d.operation,
                   d.revoked_at AS "revokedAt",
                   COALESCE(p.enabled AND p.role IN ('PERSONAL_TRAINER','GINASIO','ESPECIALISTA')
                       AND u.enabled AND u.numero_socio IS NOT NULL AND btrim(u.numero_socio) <> ''
                       AND NOT EXISTS (SELECT 1 FROM auth.tb_users other
                                       WHERE other.numero_socio = u.numero_socio AND other.id <> u.id), false) AS eligible
            FROM registos.legacy_training_delegation d
            LEFT JOIN auth.tb_users p ON p.public_id = d.professional_id
            LEFT JOIN auth.tb_users u ON u.public_id = d.practitioner_id
            ORDER BY d.id
            """, nativeQuery = true)
    List<Review> review();

    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM auth.tb_users p CROSS JOIN auth.tb_users u
                           WHERE p.public_id = :professional AND u.public_id = :practitioner
                             AND p.enabled AND p.role IN ('PERSONAL_TRAINER','GINASIO','ESPECIALISTA')
                             AND u.enabled AND u.numero_socio IS NOT NULL AND btrim(u.numero_socio) <> ''
                             AND NOT EXISTS (SELECT 1 FROM auth.tb_users other
                                             WHERE other.numero_socio = u.numero_socio AND other.id <> u.id))
            """, nativeQuery = true)
    boolean eligiblePair(@Param("professional") UUID professional, @Param("practitioner") UUID practitioner);

    @Modifying
    @Query(value = """
            INSERT INTO registos.legacy_training_delegation(professional_id, practitioner_id, operation)
            VALUES (:professional, :practitioner, :operation)
            ON CONFLICT (professional_id, practitioner_id, operation)
            DO UPDATE SET revoked_at = NULL WHERE legacy_training_delegation.revoked_at IS NOT NULL
            """, nativeQuery = true)
    int grant(@Param("professional") UUID professional, @Param("practitioner") UUID practitioner,
              @Param("operation") String operation);

    @Modifying
    @Query(value = """
            UPDATE registos.legacy_training_delegation SET revoked_at = now()
            WHERE professional_id = :professional AND practitioner_id = :practitioner
              AND operation = :operation AND revoked_at IS NULL
            """, nativeQuery = true)
    int revoke(@Param("professional") UUID professional, @Param("practitioner") UUID practitioner,
               @Param("operation") String operation);

    @Modifying
    @Query(value = """
            INSERT INTO registos.legacy_training_delegation_audit
              (administrator_id, professional_id, practitioner_id, operation, active, evidence_reference)
            VALUES (:administrator, :professional, :practitioner, :operation, :active, :evidence)
            """, nativeQuery = true)
    void recordDecision(@Param("administrator") UUID administrator, @Param("professional") UUID professional,
                        @Param("practitioner") UUID practitioner, @Param("operation") String operation,
                        @Param("active") boolean active, @Param("evidence") String evidence);
}
