package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "legacy_training_delegation", schema = "registos")
public class LegacyTrainingDelegation {
    public enum Operation { READ_RECORDS, CREATE_RECORD, EDIT_RECORD, READ_PAYMENT, CREATE_PAYMENT, RESEND_RECEIPT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID professionalId;
    private UUID practitionerId;
    @Enumerated(EnumType.STRING)
    private Operation operation;
    private Instant revokedAt;
}
