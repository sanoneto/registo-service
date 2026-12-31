package com.aneto.registo_horas_service.security;

import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

final class CoachInternalPilot {
    // Match the live session handle as well as the independently pinned public UUID.
    private static final String HANDLE_KEY = "1392e6f55f191c4d210aff13736c2b26696dd3b5adbf862fe4135e7845d939bd";
    private final String subject;
    private final JdbcTemplate db;

    static CoachInternalPilot personal(Environment env, DataSource db) {
        if (!env.getProperty("coach.local.pilot.personal",Boolean.class,false)
                || !env.getProperty("coach.local.pilot.enabled",Boolean.class,false)) return null;
        var raw=env.getProperty("coach.local.accounts","");
        if (raw.contains(",")) return null;
        return new CoachInternalPilot(env,db,CoachHistoryController.allowlist(raw));
    }

    CoachInternalPilot(Environment env, DataSource source, Set<UUID> accounts) {
        subject = Arrays.equals(env.getActiveProfiles(), new String[]{"dev"}) && accounts.size() == 1
            ? accounts.iterator().next().toString() : null;
        db = new JdbcTemplate(source);
        db.setQueryTimeout(2);
    }

    boolean matches(Authentication actor) {
        return subject != null && actor != null && actor.isAuthenticated() && subject.equals(actor.getName())
                && actor.getDetails() instanceof TrainingBearerIdentity.VerifiedUsername login
                && login.value() != null && HANDLE_KEY.equals(CoachPrivacyController.key(login.value()));
    }

    Set<UUID> plans(Authentication actor) {
        if (!matches(actor)) return Set.of();
        return Set.copyOf(db.queryForList(
            "SELECT plan_id FROM coach_local.dev_pilot_plans WHERE client_id=?",
            UUID.class, UUID.fromString(subject)));
    }
}
