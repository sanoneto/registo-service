package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;

// Lexical boundary around synchronous policy evaluation. Background jobs open
// their own scope from the persisted request. No mutable flags on Spring beans.
final class FitnessScope implements AutoCloseable {
    private static final ThreadLocal<FitnessRoutes.Approved> ROUTE = new ThreadLocal<>();
    private static final HybridTrainingPolicy POLICY = new HybridTrainingPolicy();
    private final FitnessRoutes.Approved previous;

    FitnessScope(FitnessRoutes routes, UserProfileRequest profile) {
        previous = current();
        String id = profile == null ? null : profile.getFitnessRoute();
        if (id == null) ROUTE.remove();
        else {
            if (routes == null) throw FitnessRoutes.denied("FITNESS_DISABLED");
            ROUTE.set(routes.require(id));
        }
    }

    static FitnessRoutes.Approved current() { return ROUTE.get(); }
    static boolean active() { return current() != null; }
    static HybridTrainingPolicy policy(HybridTrainingPolicy fallback) {
        return active() ? POLICY : fallback;
    }
    public void close() {
        if (previous == null) ROUTE.remove();
        else ROUTE.set(previous);
    }
}
