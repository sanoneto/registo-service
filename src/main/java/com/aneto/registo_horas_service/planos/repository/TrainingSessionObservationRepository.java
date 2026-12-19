package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.TrainingSessionObservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrainingSessionObservationRepository extends JpaRepository<TrainingSessionObservation, Long> {
    Optional<TrainingSessionObservation> findBySubjectAndPlanIdAndSessionKey(String subject, UUID planId, UUID sessionKey);
    boolean existsBySubjectAndPlanIdAndDayAndPerformedAt(String subject, UUID planId, String day, Instant performedAt);
    List<TrainingSessionObservation> findTop100BySubjectAndPlanIdOrderByPerformedAtDescIdDesc(String subject, UUID planId);
    List<TrainingSessionObservation> findTop100BySubjectAndPerformedAtGreaterThanEqualOrderByPerformedAtDescIdDesc(
            String subject, Instant since);
}
