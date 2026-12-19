package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.BodyMeasurement;
import java.util.*;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.*;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement,UUID> {
    @Query("select m from BodyMeasurement m where m.practitioner=:subject and (:subject=:actor or m.recorder=:actor) order by m.measuredOn desc, m.id")
    List<BodyMeasurement> visible(UUID subject, UUID actor);

    @Modifying
    @Query(value="""
        insert into registos.body_measurement(id, practitioner, recorder, measured_on, report, fingerprint)
        values (:id,:subject,:actor,:day,cast(:payload as jsonb),:digest)
        on conflict (practitioner,recorder,measured_on,fingerprint) do nothing
        """,nativeQuery=true)
    int append(UUID id,UUID subject,UUID actor,LocalDate day,String payload,String digest);
}
