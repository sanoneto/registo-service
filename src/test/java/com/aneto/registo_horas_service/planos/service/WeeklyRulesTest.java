package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.request.WeeklyPreferences;
import com.aneto.registo_horas_service.planos.modelos.WeeklyRules;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WeeklyRulesTest {
    @Test
    void optionalPreferencesRoundTripAndLegacyProfile() throws Exception {
        var mapper = new ObjectMapper();
        var profile = mapper.readValue("{}", UserProfileRequest.class);
        WeeklyRules.validate(profile);
        assertFalse(mapper.valueToTree(profile).has("weeklyPreferences"));
        for (int count = 1; count <= 7; count++) {
            profile.setFrequencyPerWeek(count);
            var custom = new WeeklyPreferences(Collections.nCopies(count,List.of("PERNAS","GLUTEOS")), "Rever com especialista");
            profile.setWeeklyPreferences(custom);
            WeeklyRules.validate(profile);
            assertEquals(custom, mapper.readValue(mapper.writeValueAsBytes(profile), UserProfileRequest.class).getWeeklyPreferences());
        }
    }

    @Test
    void rejectsUnknownDuplicateEmptyOrInconsistentGroupsAndInvalidNotes() {
        var profile = UserProfileRequest.builder().frequencyPerWeek(1).build();
        for (var groups : List.of(List.of("OUTRO"), List.of("CORE","CORE"), List.<String>of())) {
            profile.setWeeklyPreferences(new WeeklyPreferences(List.of(groups), null));
            assertThrows(IllegalArgumentException.class, () -> WeeklyRules.validate(profile));
        }
        for (var notes : List.of("a".repeat(301), "a\0b")) {
            profile.setWeeklyPreferences(new WeeklyPreferences(List.of(List.of("CORE")), notes));
            assertThrows(IllegalArgumentException.class, () -> WeeklyRules.validate(profile));
        }
        profile.setWeeklyPreferences(new WeeklyPreferences(List.of(List.of("CORE")), null));
        profile.setFrequencyPerWeek(2);
        assertThrows(IllegalArgumentException.class, () -> WeeklyRules.validate(profile));
    }
}
