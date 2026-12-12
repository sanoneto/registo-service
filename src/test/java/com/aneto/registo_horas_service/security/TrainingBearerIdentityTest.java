package com.aneto.registo_horas_service.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingBearerIdentityTest {
    private static final String TEST_KEY = "x".repeat(64);
    private final UUID account = UUID.randomUUID();
    private final TrainingSessionLookup sessions = mock(TrainingSessionLookup.class);
    private final TrainingBearerIdentity identity = new TrainingBearerIdentity(TEST_KEY, sessions);

    @Test
    void oldSessionKeepsItsAccountAfterUsernameChangeAndStopsOnRevocation() {
        var token = token(null, "USER", Instant.now().plusSeconds(120));
        when(sessions.resolve(token)).thenReturn(active("USER"), Optional.empty());
        var actor = identity.authenticate("Bearer " + token);
        assertEquals(account.toString(), actor.getName());
        assertEquals("current", ((TrainingBearerIdentity.VerifiedUsername) actor.getDetails()).value());
        assertNull(identity.authenticate("Bearer " + token));
    }

    @Test
    void uuidAndRoleMustMatchPersistedAccount() {
        var wrongId = token(UUID.randomUUID().toString(), "USER", Instant.now().plusSeconds(120));
        var correctId = token(account.toString(), "USER", Instant.now().plusSeconds(120));
        var invalidId = token("1-2-3-4-5", "USER", Instant.now().plusSeconds(120));
        when(sessions.resolve(wrongId)).thenReturn(active("USER"));
        when(sessions.resolve(correctId)).thenReturn(active("ESPECIALISTA"), active("USER"));
        assertNull(identity.authenticate("Bearer " + wrongId));
        assertNull(identity.authenticate("Bearer " + correctId));
        assertEquals(account.toString(), identity.authenticate("Bearer " + correctId).getName());
        assertNull(identity.authenticate("Bearer " + invalidId));
        verify(sessions, never()).resolve(invalidId);
    }

    @Test
    void expiredOrUnsignedInputNeverReachesSessionRepository() {
        var expired = token(account.toString(), "USER", Instant.now().minusSeconds(10));
        assertNull(identity.authenticate("Bearer " + expired));
        assertNull(identity.authenticate("Bearer invalid"));
        assertNull(identity.authenticate(account.toString()));
        verifyNoInteractions(sessions);
    }

    private Optional<TrainingSessionLookup.Session> active(String role) {
        return Optional.of(new TrainingSessionLookup.Session(account, "current", role, LocalDate.now()));
    }

    private String token(String id, String role, Instant expiry) {
        var jwt = Jwts.builder().setSubject("former").setExpiration(Date.from(expiry)).claim("roles", List.of(role));
        if (id != null) jwt.claim("userPublicId", id);
        return jwt.signWith(Keys.hmacShaKeyFor(TEST_KEY.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
