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
    public record InitialAssessment(java.time.LocalDate observedOn, boolean independentControl,
            boolean effortTolerated, boolean recoveryConfirmed, boolean professionalConfirmation) {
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