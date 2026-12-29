package com.aneto.registo_horas_service.planos.dto.request;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Equipment;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Goal;
import com.aneto.registo_horas_service.planos.dto.Prescription.Availability;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Preparation;

import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record PrescriptionIntake(Goal goal, List<Availability> availability, Set<Equipment> equipment,
                                 Set<Preparation> professionallyObservedPreparation, Recovery recovery,
                                 Map<Long, Long> observedPowerRevisions, InitialAssessment initialAssessment) {
    public record ExternalEvidence(String subject, String experience, String experienceBasis,
                                   List<ObservedSession> sessions, boolean personallyObserved,
                                   boolean completeRecord, boolean stablePerformance) {}

    public record ObservedSession(java.time.Instant finishedAt, String reference, String technicalEvidence,
                                  int sets, int peakRpe, int minimumRir, int fatigue, int sleepQuality,
                                  Integer soreness, boolean controlled, boolean tolerated,
                                  boolean symptomFree, boolean unrestricted, boolean completed) {}

    public record InitialAssessment(java.time.LocalDate observedOn, boolean independentControl,
            boolean effortTolerated, boolean recoveryConfirmed, boolean professionalConfirmation,
            ExternalEvidence external) {
        public InitialAssessment(java.time.LocalDate observedOn, boolean independentControl,
                boolean effortTolerated, boolean recoveryConfirmed, boolean professionalConfirmation) {
            this(observedOn, independentControl, effortTolerated, recoveryConfirmed, professionalConfirmation, null);
        }
        public boolean validOn(java.time.LocalDate today) {
            return observedOn != null && !observedOn.isAfter(today) && !observedOn.isBefore(today.minusDays(28))
                    && independentControl && effortTolerated && recoveryConfirmed && professionalConfirmation;
        }
    }

    public PrescriptionIntake(Goal goal, List<Availability> availability, Set<Equipment> equipment,
                              Set<Preparation> preparation, Recovery recovery, Map<Long, Long> power) {
        this(goal, availability, equipment, preparation, recovery, power, null);
    }
    public PrescriptionIntake(Goal goal, List<Availability> availability, Set<Equipment> equipment,
                              Set<Preparation> preparation, Recovery recovery) {
        this(goal, availability, equipment, preparation, recovery, null);
    }

    public PrescriptionIntake(Goal goal, List<Availability> availability, Set<Equipment> equipment,
                              Set<Preparation> preparation) {
        this(goal, availability, equipment, preparation, null);
    }

    // An intake can only tighten the limits subsequently derived from authorised history.
    public Recovery initialRecovery() {
        return recovery == Recovery.REDUCED ? Recovery.REDUCED : Recovery.NORMAL;
    }
}