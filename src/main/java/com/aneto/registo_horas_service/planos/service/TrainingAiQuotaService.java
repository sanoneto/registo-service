package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.repository.TrainingAiQuotaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.HexFormat;

@Service
public class TrainingAiQuotaService {
    static final String GLOBAL_SCOPE = "global";

    public static final class LimitReached extends RuntimeException {}

    private final TrainingAiQuotaRepository repository;
    private final TrainingExecutionAuthorization authorization;
    private final PlanoService plans;
    private final int userCalls;
    private final int userTokens;

    public TrainingAiQuotaService(TrainingAiQuotaRepository repository, TrainingExecutionAuthorization authorization, PlanoService plans,
            @Value("${training.ai-personalization.max-user-calls-per-day:5}") int userCalls,
            @Value("${training.ai-personalization.max-user-tokens-per-day:12000}") int userTokens) {
        if (userCalls < 0 || userCalls > 1000 || userTokens < 0 || userTokens > 2_000_000) {
            throw new IllegalArgumentException("Quota diária por conta inválida.");
        }
        this.repository = repository;
        this.authorization = authorization;
        this.plans = plans;
        this.userCalls = userCalls;
        this.userTokens = userTokens;
    }

    // Uma autorização única, independente da mudança de dia e de reinícios.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void reserveCertification(int globalCalls, int globalTokens) {
        reserve(12000, globalCalls, globalTokens);
        reserveCampaign();
    }

    static long nanoUsd(int input,int output) {
        return 750L*input + 3750L*output;
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void reserveFinancial(java.util.UUID command,int input,int output) {
        if(input<1 || input>10000 || output<1 || output>2000) throw new LimitReached();
        reserveCertification(3,36000);
        if(repository.hold(command,input,output,nanoUsd(input,output))!=1) throw new LimitReached();
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void reconcile(java.util.UUID command,String state,Integer input,Integer output,long elapsed) {
        boolean known=input!=null && output!=null && input>=0 && output>=0;
        if(repository.settle(command,state,known?input:null,known?output:null,
                known?nanoUsd(input,output):null,elapsed)!=1) throw new LimitReached();
    }

    void reserveCampaign() {
        // 10 000 entrada + 2 000 saída, em milionésimos de USD, arredondamento por excesso.
        int maxCost = 10000 * 75 / 100 + 2000 * 375 / 100;
        if (repository.reserve(LocalDate.of(2026,12,24), "cert47-gemini-flash", 12000,
                Math.min(3, 100000 / maxCost), 36000) != 1) throw new LimitReached();
    }

    @Transactional
    public void reserve(int estimate, int globalCalls, int globalTokens) {
        var actor = SecurityContextHolder.getContext().getAuthentication();
        authorization.requireSpecialist(actor);
        String scope = subjectScope(stableAccount(authorization.requireIdentity(actor)));
        reserve(LocalDate.now(ZoneOffset.UTC), scope, estimate, globalCalls, globalTokens);
    }

    void reserve(LocalDate day, String subject, int estimate, int globalCalls, int globalTokens) {
        if (repository.reserve(day, GLOBAL_SCOPE, estimate, globalCalls, globalTokens) != 1
                || repository.reserve(day, subject, estimate, userCalls, userTokens) != 1) {
            // The caller's transaction rolls back both rows if either limit denies the reservation.
            throw new LimitReached();
        }
    }

    private String stableAccount(String principal) {
        try {
            return java.util.UUID.fromString(principal).toString();
        } catch (IllegalArgumentException ex) {
            return plans.resolveUserPublicIdByUsername(principal).orElseThrow(LimitReached::new);
        }
    }

    private static String subjectScope(String principal) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(principal.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
