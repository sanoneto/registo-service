package com.aneto.registo_horas_service.registoHoras.models;

import jakarta.persistence.*;
import lombok.*;
import java.time.*;
import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Table(schema="registos", name="hours_business_entry")
public class BusinessEntry {
    @Id private UUID id;
    @Column(name="company_id") private UUID companyId;
    @Column(name="project_id") private UUID projectId;
    @Column(name="author_id") private UUID authorId;
    @Column(name="work_day") private LocalDate workDay;
    private LocalTime started;
    private LocalTime finished;
}
