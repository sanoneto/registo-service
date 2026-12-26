package com.aneto.registo_horas_service.nutrition.diary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

interface UsageLedger extends JpaRepository<UsageReservation,UUID> {
    long countBySubjectKeyAndUsageDayGreaterThanEqual(String subject, LocalDate start);
    long countByUsageDay(LocalDate day);

    @Query("select sum(r.reservedEur) from UsageReservation r where r.usageDay>=:start")
    BigDecimal reserved(LocalDate start);

    @Modifying
    @Query("delete from UsageReservation r where r.usageDay<:start")
    void expire(LocalDate start);
}
