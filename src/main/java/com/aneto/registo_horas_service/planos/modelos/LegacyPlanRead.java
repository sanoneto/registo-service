package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Immutable
@Table(schema = "registos", name = "legacy_plan_read")
@IdClass(LegacyPlanRead.Key.class)
public class LegacyPlanRead {
    public record Key(UUID planId, UUID readerId, String readerKind) implements java.io.Serializable {}
    @Id @Column(name="plan_id") private UUID planId;
    @Id @Column(name="reader_id") private UUID readerId;
    @Id @Column(name="reader_kind") private String readerKind;
    @Column(name="original_name") private String originalName;
    @Column(name="original_link") private String originalLink;
    @Column(name="recorded_by") private String recordedBy;
    @Column(name="evidence") private String evidence;
    @Column(name="revoked_at") private Instant revokedAt;
}
