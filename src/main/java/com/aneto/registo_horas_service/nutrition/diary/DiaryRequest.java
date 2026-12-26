package com.aneto.registo_horas_service.nutrition.diary;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import java.math.BigDecimal;

@Entity
@Table(schema="registos", name="nutrition_ai_request")
class DiaryRequest {
    @Id UUID id;
    UUID ownerId;
    UUID requestKey;
    Instant createdAt;
    boolean confirmed;
    String provider = "mock-v1";
    BigDecimal cost = BigDecimal.ZERO;
}
