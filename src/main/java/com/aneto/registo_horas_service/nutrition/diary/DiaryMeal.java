package com.aneto.registo_horas_service.nutrition.diary;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDate;
import java.util.*;

@Entity
@Table(schema="registos", name="nutrition_meal")
class DiaryMeal {
    @Id UUID id;
    UUID ownerId;
    LocalDate day;
    String slot;
    @Version Long revision;
    @JdbcTypeCode(SqlTypes.JSON) List<DiaryCatalog.Item> items;
}
