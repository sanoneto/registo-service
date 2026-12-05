package com.aneto.registo_horas_service.registoHoras.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class SubscriptionPackageValidator {

    private static final long CACHE_TTL_SECONDS = 30L;

    private static final Set<String> ALL_ACCESS_CODES = Set.of(
            "SUITE_COMPLETA",
            "PRO_MENSAL",
            "PRO_ANUAL",
            "PROACT_ALL_IN_ONE",
            "ALL_IN_ONE",
            "FULL_ACCESS",
            "COMPLETO"
    );

    private static final Set<String> PLANOS_TREINOS_CODES = Set.of(
            "PLANOS_TREINOS",
            "PLANO_TREINOS",
            "PLANOS",
            "TREINOS",
            "PLANO_DE_TREINO",
            "PLANOS_DE_TREINO",
            "SUITE_COMPLETA",
            "PRO_MENSAL",
            "PRO_ANUAL",
            "PROACT_ALL_IN_ONE",
            "ALL_IN_ONE",
            "FULL_ACCESS",
            "COMPLETO"
    );

    private final List<RestClient> restClients;
    private final Map<String, CachedEntitlement> cache = new ConcurrentHashMap<>();

    public SubscriptionPackageValidator(
            @Value("${proact.billing.base-url:http://billing-service:8085}") String billingBaseUrl,
            @Value("${proact.billing.fallback-url:http://localhost:8085}") String fallbackBaseUrl
    ) {
        LinkedHashSet<String> candidateUrls = new LinkedHashSet<>();
        if (billingBaseUrl != null && !billingBaseUrl.isBlank()) {
            candidateUrls.add(billingBaseUrl.trim().replaceAll("/+$", ""));
        }
        if (fallbackBaseUrl != null && !fallbackBaseUrl.isBlank()) {
            candidateUrls.add(fallbackBaseUrl.trim().replaceAll("/+$", ""));
        }
        if (candidateUrls.isEmpty()) {
            candidateUrls.add("http://localhost:8085");
        }

        this.restClients = candidateUrls.stream()
                .map(url -> RestClient.builder().baseUrl(url).build())
                .toList();
    }

    public Set<String> getActiveModuleCodes(String userPublicId, String bearerToken) {
        if (userPublicId == null || userPublicId.isBlank()) {
            log.warn("[SubscriptionPackageValidator] userPublicId vazio ou nulo");
            return Set.of();
        }

        String key = userPublicId.trim();
        CachedEntitlement cached = cache.get(key);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.codes();
        }

        Exception lastError = null;
        for (RestClient client : restClients) {
            try {
                SubscriptionSummaryDTO sub = client.get()
                        .uri("/api/v1/billing/subscription/{userPublicId}", key)
                        .headers(headers -> {
                            if (bearerToken != null && !bearerToken.isBlank()) {
                                String raw = bearerToken.trim();
                                headers.set(HttpHeaders.AUTHORIZATION,
                                        raw.toLowerCase(Locale.ROOT).startsWith("bearer ") ? raw : "Bearer " + raw);
                            }
                        })
                        .retrieve()
                        .body(SubscriptionSummaryDTO.class);

                Set<String> resolved = extractActiveCodes(sub);
                log.debug("[SubscriptionPackageValidator] userPublicId={} -> activeCodes={}", key, resolved);
                cache.put(key, new CachedEntitlement(resolved, Instant.now().plusSeconds(CACHE_TTL_SECONDS)));
                return resolved;
            } catch (Exception e) {
                lastError = e;
            }
        }

        log.warn("[SubscriptionPackageValidator] Falha ao consultar subscrição de {} em todos os hosts configurados: {}",
                key, lastError != null ? lastError.getMessage() : "erro desconhecido");
        return cached != null ? cached.codes() : Set.of();
    }

    public boolean hasPlanosTreinosAccess(String userPublicId, String bearerToken) {
        Set<String> activeCodes = getActiveModuleCodes(userPublicId, bearerToken);
        for (String code : activeCodes) {
            if (ALL_ACCESS_CODES.contains(code) || PLANOS_TREINOS_CODES.contains(code)) {
                return true;
            }
        }
        log.warn("[SubscriptionPackageValidator] Acesso negado para userPublicId={} | codesAtivos={}", userPublicId, activeCodes);
        return false;
    }

    public void requirePlanosTreinosAccess(
            String userPublicId,
            String bearerToken,
            Collection<? extends String> authorities
    ) {
        boolean isPrivileged = authorities != null && authorities.stream()
                .map(this::normalizeCode)
                .anyMatch(auth ->
                        "ROLE_ADMIN".equals(auth)
                                || "ADMIN".equals(auth)
                                || "ROLE_ESPECIALISTA".equals(auth)
                                || "ESPECIALISTA".equals(auth)
                );

        if (isPrivileged) {
            return;
        }

        if (!hasPlanosTreinosAccess(userPublicId, bearerToken)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Subscrição ativa sem pacote PLANOS_TREINOS."
            );
        }
    }

    private Set<String> extractActiveCodes(SubscriptionSummaryDTO sub) {
        if (sub == null || !Boolean.TRUE.equals(sub.hasSubscription())) {
            return Set.of();
        }

        String status = normalizeCode(sub.status());
        if (!"ACTIVE".equals(status) && !"TRIALING".equals(status)) {
            return Set.of();
        }

        Set<String> codes = new LinkedHashSet<>();
        if (sub.activeModuleCodes() != null) {
            for (String code : sub.activeModuleCodes()) {
                String norm = normalizeCode(code);
                if (!norm.isEmpty()) codes.add(norm);
            }
        }

        String singleModule = normalizeCode(sub.moduleCode());
        if (!singleModule.isEmpty()) codes.add(singleModule);

        String singlePlan = normalizeCode(sub.planCode());
        if (!singlePlan.isEmpty()) codes.add(singlePlan);

        return Collections.unmodifiableSet(codes);
    }

    private String normalizeCode(String raw) {
        if (raw == null) return "";
        String noAccents = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return noAccents
                .toUpperCase(Locale.ROOT)
                .replaceAll("[\\s-]+", "_");
    }

    private record CachedEntitlement(Set<String> codes, Instant expiresAt) {}

    public record SubscriptionSummaryDTO(
            Boolean hasSubscription,
            UUID userPublicId,
            String planCode,
            String moduleCode,
            String status,
            Boolean cancelAtPeriodEnd,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            String stripeSubscriptionId,
            List<String> activeModuleCodes
    ) {}
}