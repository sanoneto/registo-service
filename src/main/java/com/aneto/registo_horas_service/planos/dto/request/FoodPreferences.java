package com.aneto.registo_horas_service.planos.dto.request;

public record FoodPreferences(String schedule, String likes, String allergies, String restrictions) {
    public FoodPreferences {
        for(String s:new String[]{schedule,likes,allergies,restrictions})
            if(s!=null && (s.length()>350 || s.chars().anyMatch(Character::isISOControl)))
                throw new IllegalArgumentException("Verifique as preferências alimentares.");
    }
}
