package com.aneto.registo_horas_service.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class TrainingBearerTestSupport {
    private TrainingBearerTestSupport() {}

    public static TrainingBearerIdentity identity(String secret) {
        var parser = Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).build();
        var sessions = mock(TrainingSessionLookup.class);
        when(sessions.resolve(anyString())).thenAnswer(call -> {
            var claims = parser.parseClaimsJws(call.getArgument(0, String.class)).getBody();
            var username = claims.getSubject();
            var claim = claims.get("userPublicId", String.class);
            var id = claim == null ? UUID.nameUUIDFromBytes(username.getBytes(StandardCharsets.UTF_8)) : UUID.fromString(claim);
            var role = claims.get("roles", List.class).getFirst().toString();
            return Optional.of(new TrainingSessionLookup.Session(id, username, role, LocalDate.of(2000, 1, 1)));
        });
        return new TrainingBearerIdentity(secret, sessions);
    }
}
