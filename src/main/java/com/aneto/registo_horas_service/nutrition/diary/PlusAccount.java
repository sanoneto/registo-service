package com.aneto.registo_horas_service.nutrition.diary;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(schema="registos",name="nutrition_plus_dev")
class PlusAccount {
    @Id UUID ownerId;
    LocalDate cycle;
    boolean active;
    Instant consentAt;
    @Version Long revision;
}
