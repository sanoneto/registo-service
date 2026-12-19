package com.aneto.registo_horas_service.planos.dto;

public record ClinicalScreening(
        Boolean activeRegularly,
        Boolean concerningSymptoms,
        Boolean knownCondition,
        FunctionalCapacity functionalCapacity
) {
    public enum FunctionalCapacity {
        INDEPENDENT, NEEDS_ADAPTATION, UNKNOWN
    }
}
