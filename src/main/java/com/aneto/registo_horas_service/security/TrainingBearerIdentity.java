package com.aneto.registo_horas_service.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
public class TrainingBearerIdentity {
    private final JwtParser parser;
    private final TrainingSessionLookup sessions;

    public TrainingBearerIdentity(@Value("${jwt.secret:}") String secret, TrainingSessionLookup sessions) {
        this.sessions = sessions;
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        parser = key.length < 32 ? null : Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(key)).build();
    }

    Authentication authenticate(String authorization) {
        return authenticate(authorization, false);
    }

    Authentication authenticateCompanyMember(String authorization) {
        return authenticate(authorization, true);
    }

    private Authentication authenticate(String authorization, boolean requirePublicId) {
        if (parser == null || authorization == null || !authorization.startsWith("Bearer ")) return null;
        try {
            String bearer = authorization.substring(7);
            var claims = parser.parseClaimsJws(bearer).getBody();
            if (claims.getExpiration() == null || claims.getSubject() == null || claims.getSubject().isBlank()) return null;

            if (!(claims.get("roles") instanceof List<?> roles)) return null;
            String publicId = claims.get("userPublicId", String.class);
            if (requirePublicId && publicId == null) return null;
            if (claims.containsKey("userPublicId")
                    && (publicId == null || !UUID.fromString(publicId).toString().equalsIgnoreCase(publicId))) return null;
            var session = sessions.resolve(bearer).orElse(null);
            if (session == null || session.publicId() == null || session.username() == null
                    || session.username().isBlank() || session.role() == null
                    || (publicId != null && !session.publicId().equals(UUID.fromString(publicId)))) return null;

            String liveRole = session.role().trim().toUpperCase(Locale.ROOT);
            String authority = liveRole.startsWith("ROLE_") ? liveRole : "ROLE_" + liveRole;
            boolean authorized = roles.stream().filter(String.class::isInstance).map(String.class::cast)
                    .map(role -> role.trim().toUpperCase(Locale.ROOT))
                    .filter(role -> !role.isEmpty())
                    .map(signed -> signed.startsWith("ROLE_") ? signed : "ROLE_" + signed)
                    .anyMatch(authority::equals);
            if (!authorized) return null;
            Object principal = requirePublicId ? session.publicId() : session.publicId().toString();
            var authentication = new UsernamePasswordAuthenticationToken(principal, null,
                    List.of(new SimpleGrantedAuthority(authority)));
            authentication.setDetails(new VerifiedUsername(session.username()));
            return authentication;
        } catch (JwtException | IllegalArgumentException invalidToken) {
            return null;
        }
    }

    public record VerifiedUsername(String value) {}
}
