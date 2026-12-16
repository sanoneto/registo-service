package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.service.PrescriptionGeneration.PhaseOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OptRecommendationTest {
    private final ProtocolRegistry registry = new ProtocolRegistry();

    private PhaseOption option(String id, boolean eligible, String... gaps) {
        return new PhaseOption(id, registry.require(id).label(), eligible, eligible ? "ELIGIBLE" : "REVIEW_REQUIRED", 6, List.of(gaps), 2);
    }

    @Test void allFiveRegistryPhasesCanBeSelectedWhenAloneEligible() {
        assertEquals(5, registry.rules().size());
        for (var goal : registry.rules()) {
            var options = registry.rules().stream().map(r -> option(r.id(), r == goal)).toList();
            var decision = PrescriptionGeneration.choosePhase(options, goal.goals().iterator().next().name(), false);
            assertEquals(goal.id(), decision.recommended());
        }
    }

    @Test void safeRefusalWithoutCandidates() {
        assertNull(PrescriptionGeneration.choosePhase(List.of(option("nasm_potencia", false)), "POWER", false).recommended());
    }

    @Test void strengthSpecificityDoesNotOutrankRecoveryOrCoverage() {
        var base = option("nasm_resistencia_forca", true);
        var maximum = option("nasm_forca_maxima", true);
        var both = List.of(base, maximum);
        assertEquals(maximum.protocol(), PrescriptionGeneration.choosePhase(both, "STRENGTH", false).recommended());
        assertEquals(base.protocol(), PrescriptionGeneration.choosePhase(both, "STRENGTH", true).recommended());
        assertEquals(base.protocol(), PrescriptionGeneration.choosePhase(List.of(base,
                option(maximum.protocol(), true, "NO_CORE")), "STRENGTH", false).recommended());
    }
}