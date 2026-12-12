package com.aneto.registo_horas_service.planos.modelos;

import com.aneto.registo_horas_service.planos.dto.TrainingHistory;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "training_session_observation", schema = "registos")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class TrainingSessionObservation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String subject;
    @Column(name = "session_key")
    private UUID sessionKey;
    @Column(name = "plan_id")
    private UUID planId;
    @Column(name = "plan_version")
    private String planVersion;
    private String day;
    @Column(name = "performed_at")
    private Instant performedAt;
    @Column(name = "training_week")
    private LocalDate trainingWeek;
    @Column(name = "recorded_at")
    private Instant recordedAt;
    @Column(name = "recorded_by")
    private String recordedBy;
    @Column(name = "request_digest")
    private String requestDigest;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private TrainingHistory.Details details;

    public TrainingSessionObservation(String subject, String requestDigest, TrainingHistory.Session session) {
        this.subject = subject;
        this.requestDigest = requestDigest;
        sessionKey = session.sessionKey();
        planId = session.planId();
        planVersion = session.planVersion();
        day = session.day();
        performedAt = session.performedAt();
        trainingWeek = session.trainingWeek();
        recordedAt = session.recordedAt();
        recordedBy = session.recordedBy();
        details = session.details();
    }

    public TrainingHistory.Session snapshot() {
        return new TrainingHistory.Session(sessionKey, planId, planVersion, day, performedAt, trainingWeek,
                recordedAt, recordedBy, details);
    }
}
