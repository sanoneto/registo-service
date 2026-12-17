package com.aneto.registo_horas_service.planos.modelos;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@AllArgsConstructor
@NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(schema="registos",name="nutrition_revision")
public class NutritionRevision {
    @Id private UUID id;
    private UUID planId;
    private int version;
    private UUID author;
    private String subject;
    private Instant recordedAt;
    private String status;
    @JdbcTypeCode(SqlTypes.JSON) private String payload;
}
