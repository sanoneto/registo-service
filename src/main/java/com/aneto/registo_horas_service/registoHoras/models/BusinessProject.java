package com.aneto.registo_horas_service.registoHoras.models;

import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;
import java.math.BigDecimal;

@Entity
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Table(schema="registos", name="hours_business_project")
public class BusinessProject {
    @Id private UUID id;
    @Column(name="company_id") private UUID companyId;
    private String name;
    private String client;
    private int budget;
    private BigDecimal rate;
    private BigDecimal cost;
    private boolean billable;
}
