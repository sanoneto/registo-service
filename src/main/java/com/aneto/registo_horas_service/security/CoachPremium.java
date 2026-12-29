package com.aneto.registo_horas_service.security;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/** DEV only. The allow-list contains account digests, never client-supplied roles. */
final class CoachPremium {
    static final int MAX_INPUT=2000, MAX_OUTPUT=500;
    static final int MAX_COST=cost(MAX_INPUT,MAX_OUTPUT);
    private final Set<String> accounts;

    CoachPremium(String configured) {
        accounts=Arrays.stream(configured.split(",")).map(String::trim)
            .filter(value -> value.matches("[0-9a-f]{64}")).collect(Collectors.toUnmodifiableSet());
    }

    boolean includes(String key) { return accounts.contains(key); }

    // Conservative synthetic token unit: one UTF-8 byte plus a fixed prompt allowance.
    int input(CoachSimulation.Intent intent, String account, List<String> facts) {
        if (intent!=CoachSimulation.Intent.SUMMARY || !accounts.contains(account)) return -1;
        int units=64;
        for (String fact:facts) {
            units+=1+fact.getBytes(StandardCharsets.UTF_8).length;
            if (units>MAX_INPUT) return -1;
        }
        return units;
    }

    // Simulated micro-USD, rounded up once. No connection to billing.
    static int cost(int input, int output) {
        return (input+6*output+3)/4;
    }

    static List<String> summary(List<String> facts) {
        var result=new ArrayList<String>();
        result.add("Exercícios apresentados: "+facts.size());
        result.add("Início: "+facts.getFirst());
        if (facts.size()>1) result.add("Fim: "+facts.getLast());
        return List.copyOf(result);
    }
}
