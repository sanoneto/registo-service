package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;

@Entity
@Table(name = "training_ai_daily_quota", schema = "registos")
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class TrainingAiDailyQuota {
    @EmbeddedId
    private Key key;
    private Integer attempts;
    private Integer tokens;

    @Embeddable
    public record Key(@Column(name = "quota_day") LocalDate day,
                      @Column(name = "quota_scope") String scope) implements Serializable {}
}
