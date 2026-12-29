package com.aneto.registo_horas_service.nutrition.diary;

import java.util.*;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

interface WaterLogs extends JpaRepository<WaterLog,UUID> {
    Optional<WaterLog> findByOwnerIdAndId(UUID owner,UUID id);
    List<WaterLog> findByOwnerIdAndDayBetweenOrderByDay(UUID owner,LocalDate from, LocalDate to);
    List<WaterLog> findByOwnerIdOrderByDay(UUID owner);
    void deleteByOwnerId(UUID owner);
}
