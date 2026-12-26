package com.aneto.registo_horas_service.nutrition.diary;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema="registos",name="nutrition_meter_dev")
class UsageReservation {
    @Id UUID id;
    String subjectKey;
    LocalDate usageDay;
    BigDecimal reservedEur;
}
