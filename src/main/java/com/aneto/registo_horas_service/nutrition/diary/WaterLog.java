package com.aneto.registo_horas_service.nutrition.diary;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.LocalDate;

@Entity
@Table(schema="registos", name="nutrition_water_log")
class WaterLog {
    @Id UUID id;
    UUID ownerId;
    LocalDate day;
    int ml;
    @Version Long revision;
}
