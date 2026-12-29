package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.Snapshot;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.SessionGuide;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.repository.WorkoutSessionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacySessionGuideTest {
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ObjectMapper json = new ObjectMapper();
    private final LegacySessionGuide adapter = new LegacySessionGuide(sessions, json, true);
    private final UUID id = UUID.randomUUID();

    private TrainingPlanResponse plan(String experience) {
        var day = DayOfWeek.MONDAY;
        var blocks = List.of(Purpose.WORK, Purpose.CORE).stream().map(p -> new Block(p, List.of(
                new Item(new OptPhasePolicy.ExerciseDose(p == Purpose.WORK ? 1L : 2L, 3,
                        ProtocolRegistry.Role.CONTROL, 1, 8, ProtocolRegistry.Tempo.CONTROLLED_202, null, false), 0)), 0, 0)).toList();
        var session = new Session(day, blocks, new PreparationTimes(5, 2, 1, 3));
        var timing = new Duration(64, 0, 30, 480, 180, List.of(), 62);
        var result = new Result("VALID", new Plan("v1","v1",List.of(session)), Map.of(day,754),
                Map.of(day,timing), Map.of(), List.of(), List.of());
        var exercises = List.of(1L,2L).stream().map(n -> TrainingExercise.builder()
                .name("E"+n).exerciseId(n).sets("1").reps("8").intensity("40% 1RM").videoUrl("qa").build()).toList();
        return TrainingPlanResponse.builder().plan(List.of(new TrainingDay("A", exercises)))
                .userProfile(UserProfileRequest.builder().studentUsername("qa").exerciseHistory(experience).build())
                .deterministicPrescription(result).executionEligible(true).personalSessionEligible(true).build();
    }

    @ParameterizedTest
    @CsvSource({"sedentary,LOW", "intermediate_1_2y,MODERATE", "elite_5y,HIGH"})
    void projectsOnlyApprovedPositions(String history, String level) throws Exception {
        var stored = plan(history);
        byte[] before = json.writeValueAsBytes(stored);
        var response = adapter.view(stored, id.toString(), "qa");
        assertArrayEquals(before, json.writeValueAsBytes(stored));
        assertEquals(stored, response.toBuilder().sessionGuides(null).build());
        assertSame(response, adapter.view(response, id.toString(), "qa"));
        var guide = response.getSessionGuides().get("A");
        assertEquals(guide, LegacySessionGuide.forExecution(stored,"A"));
        assertEquals(level, guide.level());
        assertEquals(List.of("WARM_UP","MOBILITY","PREP","WORK","CORE","COOL_DOWN"),
                guide.phases().stream().map(SessionGuide.Phase::key).toList());
        assertEquals(List.of(0,1), guide.phases().stream().flatMap(p -> p.indices().stream()).toList());
        assertEquals(754, guide.phases().stream().mapToInt(SessionGuide.Phase::seconds).sum());
        verifyNoInteractions(sessions);
    }

    @Test
    void incompatibleOrRestrictedRecordsRemainUntouched() {
        var plan = plan("sedentary");
        for (var skip : List.of(plan.toBuilder().legacyReadOnly(true).build(),
                plan.toBuilder().executionEligible(false).build(), plan.toBuilder().deterministicPrescription(null).build(),
                plan("unknown"), plan.toBuilder().sessionGuides(Map.of()).build())) {
            assertSame(skip, adapter.view(skip, id.toString(), "qa"));
        }
        plan.getPlan().getFirst().getExercises().getFirst().setSets("2");
        assertSame(plan, adapter.view(plan, id.toString(), "qa"));
        assertNull(LegacySessionGuide.forExecution(plan, "A"));
    }

    @Test
    void missingBreakdownNeverCreatesAnExtraDose() {
        var stored = plan("sedentary");
        var original = stored.getDeterministicPrescription();
        var day = DayOfWeek.MONDAY;
        var session = new Session(day,original.plan().sessions().getFirst().blocks());
        var week = new Plan("v1","v1",List.of(session));
        var time = new Duration(64,0,30,360,180,List.of(),62);
        stored.setDeterministicPrescription(new Result("VALID",week,Map.of(day,634),
                Map.of(day,time),Map.of(),List.of(),List.of()));
        var phases = adapter.view(stored,id.toString(),"qa").getSessionGuides().get("A").phases();
        assertEquals(List.of("WARM_UP","WORK","CORE","COOL_DOWN"), phases.stream().map(SessionGuide.Phase::key).toList());
        assertEquals(360, phases.getFirst().seconds());
        for (var times : List.of(Map.<DayOfWeek,Duration>of(),Map.of(day,time))) {
            stored.setDeterministicPrescription(new Result("VALID",week,Map.of(day,633),
                    times,Map.of(),List.of(),List.of()));
            assertSame(stored,adapter.view(stored,id.toString(),"qa"));
        }
    }
    @Test
    void rollbackResumesAndProtectsPhaseProgress() throws Exception {
        var stored = plan("sedentary");
        var rollback = new LegacySessionGuide(sessions,json,false);
        String old = """
                {"completed":[],"active":{"donePhases":["WARM_UP"],"entries":[
                {"name":"E1","number":1,"targetReps":"8"},{"name":"E2","number":1,"targetReps":"8"}]}}
                """;
        when(sessions.findSnapshot("qa",id,"A")).thenReturn(Optional.of(new Snapshot(2,old)), Optional.empty());
        assertSame(stored, rollback.view(stored,id.toString(),"other"));
        var guide = rollback.view(stored,id.toString(),"qa").getSessionGuides().get("A");
        assertEquals(LegacySessionGuide.forExecution(stored,"A"),guide);
        var day = stored.getPlan().getFirst();
        String next = PrescriptionSessionContract.retainProgress(old,old.replace("\"donePhases\":[\"WARM_UP\"],",""));
        assertEquals(json.readTree(old),json.readTree(next));
        assertNull(PrescriptionSessionContract.check(day,old,next,guide));
        assertThrows(IllegalArgumentException.class, () -> PrescriptionSessionContract.check(day,old,
                old.replace("WARM_UP","WORK"),guide));
        assertSame(stored,rollback.view(stored,id.toString(),"qa"));
    }
}
