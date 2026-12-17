package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.ExerciseClassificationProposal;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ExerciseClassificationProposalRepository extends JpaRepository<ExerciseClassificationProposal, Long> {
    Optional<ExerciseClassificationProposal> findFirstByExerciseIdOrderByIdDesc(Long exerciseId);

    @Query("select distinct p.exerciseId from ExerciseClassificationProposal p")
    List<Long> classifiedIds();

    @Query("select p from ExerciseClassificationProposal p where p.id in (select max(q.id) from ExerciseClassificationProposal q where q.rejectedAt is null group by q.exerciseId)")
    List<ExerciseClassificationProposal> latestForCoverage();

    @Query("select p from ExerciseClassificationProposal p where p.id in (select max(q.id) from ExerciseClassificationProposal q group by q.exerciseId)")
    List<ExerciseClassificationProposal> latestDecisions();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ExerciseClassificationProposal p where p.id = :id")
    Optional<ExerciseClassificationProposal> lockById(Long id);
}
