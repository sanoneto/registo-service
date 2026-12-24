package com.aneto.registo_horas_service.planos.dto.request;

import com.aneto.registo_horas_service.planos.dto.Prescription.Recovery;

/** Null means unknown. The occupation is never used as a clinical or dosing criterion. */
public record TrainingRoutine(String profession, Level workload, Double workHours, Double seatedHours,
        Double standingHours, Schedule schedule, Level outsideActivity, Double sleepHours,
        Sleep sleepQuality, Level stress, Boolean limitsRecovery) {
    public enum Level { LOW, MODERATE, HIGH }
    public enum Schedule { REGULAR, SHIFTS, NIGHT, MIXED }
    public enum Sleep { POOR, FAIR, GOOD }

    public TrainingRoutine {
        if (profession != null) {
            profession = profession.strip();
            if (profession.length()>80 || profession.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Profissão inválida.");
        }
        for (Double hours : new Double[]{workHours,seatedHours,standingHours,sleepHours})
            if (hours != null && (!Double.isFinite(hours) || hours<0 || hours>24))
                throw new IllegalArgumentException("As horas diárias devem estar entre 0 e 24.");
        if ((seatedHours==null?0:seatedHours)+(standingHours==null?0:standingHours)>24)
            throw new IllegalArgumentException("O tempo sentado e em pé ultrapassa um dia.");
    }

    public Recovery recovery(Recovery baseline) {
        return Boolean.TRUE.equals(limitsRecovery) ? Recovery.REDUCED : baseline;
    }

    public String guidance() {
        var cues = new java.util.ArrayList<String>();
        if (workload==Level.HIGH || outsideActivity==Level.HIGH) cues.add("esforço fora do treino");
        if (schedule!=null && schedule!=Schedule.REGULAR) cues.add("turnos e descanso entre sessões");
        if (sleepQuality==Sleep.POOR) cues.add("qualidade do sono");
        if (stress==Level.HIGH) cues.add("stress referido");
        return (cues.isEmpty() ? "" : " · Rever com o especialista antes de progredir — " + String.join(", ",cues) + ".")
                + (Boolean.TRUE.equals(limitsRecovery) ? " · Recuperação reduzida por limitação indicada na rotina." : "");
    }
}
