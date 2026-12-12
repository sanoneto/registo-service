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

    public TrainingBearerIdentity(@Value("${jwt.secret:}") String secret) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        parser = key.length < 32 ? null : Jwts.parserBuilder().setSigningKey(Keys.hmacShaKeyFor(key)).build();
    }

    Authentication authenticate(String authorization) {
        if (parser == null || authorization == null || !authorization.startsWith("Bearer ")) return null;
        try {
            var claims = parser.parseClaimsJws(authorization.substring(7)).getBody();
            if (claims.getExpiration() == null || claims.getSubject() == null || claims.getSubject().isBlank()) return null;

            String publicId = claims.get("userPublicId", String.class);
            String principal = publicId == null || publicId.isBlank()
                    ? claims.getSubject() : UUID.fromString(publicId).toString();
            if (!(claims.get("roles") instanceof List<?> roles)) return null;

            var authorities = roles.stream().filter(String.class::isInstance).map(String.class::cast)
                    .map(role -> role.trim().toUpperCase(Locale.ROOT))
                    .filter(role -> !role.isEmpty())
                    .map(role -> new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role))
                    .toList();
            var authentication = new UsernamePasswordAuthenticationToken(principal, null, authorities);
            authentication.setDetails(new VerifiedUsername(claims.getSubject()));
            return authentication;
        } catch (JwtException | IllegalArgumentException invalidToken) {
            return null;
        }
    }

    public record VerifiedUsername(String value) {}
}
