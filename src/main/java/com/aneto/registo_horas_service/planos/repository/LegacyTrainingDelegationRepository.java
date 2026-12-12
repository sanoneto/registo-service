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
            INSERT INTO registos.legacy_training_applied_operation(fingerprint) VALUES (:fingerprint)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int reserve(@Param("fingerprint") String fingerprint);
}
