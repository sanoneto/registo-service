package com.aneto.registo_horas_service.security;

import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class TrainingSessionLookup {
    private final PlanoRepository plans;

    public record Session(UUID publicId, String username, String role, LocalDate accountChangedOn) {}

    public Optional<Session> resolve(String bearer) {
        try {
            // Bind a digest so Hibernate bind logging never records the bearer credential.
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(bearer.getBytes(StandardCharsets.UTF_8)));
            var owners = plans.findVerifiedSession(digest);
            if (owners.size() != 1) return Optional.empty();
            var owner = owners.getFirst();
            return Optional.of(new Session(owner.getPublicId(), owner.getUsername(), owner.getRole(),
                    owner.getAccountChangedOn()));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
