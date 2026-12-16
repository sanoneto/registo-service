package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor
@Table(schema="registos", name="body_measurement")
public class BodyMeasurement {
    @Id private UUID id;
    private UUID practitioner;
    private UUID recorder;
    private LocalDate measuredOn;
    private String fingerprint;
    @JdbcTypeCode(SqlTypes.JSON) private String report;
}
