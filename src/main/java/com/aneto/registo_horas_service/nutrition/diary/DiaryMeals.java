package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.data.jpa.repository.*;
import java.time.LocalDate;
import java.util.*;

interface DiaryMeals extends JpaRepository<DiaryMeal,UUID> {
    List<DiaryMeal> findByOwnerIdAndDayBetweenOrderByDay(UUID owner, LocalDate from, LocalDate to);
    List<DiaryMeal> findByOwnerIdOrderByDay(UUID owner);
    Optional<DiaryMeal> findByOwnerIdAndId(UUID owner, UUID id);
    @Query("select p.id from Plano p where p.clienteId=:owner and p.contaAssociada=true and p.estadoPlano=com.aneto.registo_horas_service.planos.enums.EstadoPlano.ATIVO order by p.dataInicio desc, p.id")
    List<UUID> activePlans(UUID owner);

    void deleteByOwnerId(UUID owner);

    @Query(value="""
        select performed_at from registos.training_session_observation
        where subject=:subject and performed_at>=:since and performed_at<:until order by performed_at
        """,nativeQuery=true)
    List<java.time.Instant> workouts(String subject, java.time.Instant since, java.time.Instant until);
}
