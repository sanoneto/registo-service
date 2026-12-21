package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.*;
import com.aneto.registo_horas_service.planos.dto.AiPersonalization.*;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Observation;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Readiness;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Screening;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.Preparation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.DayOfWeek;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainingReadinessMatrixTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int[] AGES = {20, 32, 46, 67, 82, 16, 55};
    private static final int[] DURATIONS = {20, 30, 45, 60, 90, 30, 60};
    private record Row(String profile, int age, int days, int minutes, Context context, boolean sedentary) {}
    private record Modern(String status, List<Integer> exercises, Object sessionSeconds, Object volume, Object selection,
                          Object plan, List<String> issues, Integer structuralScore, double elapsedMs) {}
    private record Legacy(String result, List<TrainingDay> plan, List<Integer> exercises, List<Integer> estimatedSeconds,
                          String safety, Double elapsedMs) {}
    private record ResultRow(Row profile, Legacy legacy, Modern java, Modern personalized, Metrics provider,
                             AidResult ai, String profileAssessment) {}
    private record AidResult(String state, String reason, int replacements) {}

    @Test
    void comparesThirtyFiveSyntheticProfilesWithTheSameInputsAndStoresFullPlans() throws Exception {
        var registry = new ProtocolRegistry();
        var baselinePolicy = new PrescriptionPolicy("readiness-fixture", "25,20,20,15,10,5,5", 8, 12, 12, "3,4,2", "85,95,80");
        var metadata = mock(ExerciseCatalogMetadataRepository.class);
        var inventory = mock(ExerciseRepository.class);
        var fixture = catalogueFixture();
        when(metadata.findAllByStateOrderByExerciseId(ExerciseCatalogMetadata.State.VERIFIED)).thenReturn(fixture);
        when(metadata.findAllById(any())).thenReturn(fixture);
        when(inventory.findAllById(any())).thenReturn(fixture.stream().map(row ->
                Exercises.builder().id(row.getExerciseId()).name("SYNTHETIC-" + row.getExerciseId()).build()).toList());
        var opt = new OptPhasePolicy(registry, metadata);
        var eligible = new ExerciseEligibilityFilter(metadata, inventory);
        var duration = new SessionDurationCalculator();
        var volume = new MuscleVolumeCalculator();
        var ranker = new ExerciseRanker(baselinePolicy);
        var validator = new PrescriptionValidator(opt, baselinePolicy, duration, volume);
        var engine = new PrescriptionOrchestrator(registry, opt, eligible,
                new WeeklyPrescriptionPlanner(ranker, duration, volume, validator, baselinePolicy), validator, duration, volume);

        var provider = mock(ChatModel.class);
        ObjectProvider<ChatModel> providers = mock(ObjectProvider.class);
        when(providers.getIfAvailable()).thenReturn(provider);
        when(provider.call(any(Prompt.class))).thenAnswer(call -> {
            var offer = JSON.readValue(((Prompt) call.getArgument(0)).getInstructions().getLast().getContent(), Offer.class);
            var outcome = new Advice(AiPersonalizationGateway.VERSION, offer.slots().stream().map(slot -> {
                var ordered = new ArrayList<>(slot.choices().stream().map(Choice::exerciseId).toList());
                if (slot.slot() == 0 && !ordered.isEmpty()) ordered.addFirst(ordered.removeLast());
                return new Ranking(slot.slot(), ordered);
            }).toList(), java.util.stream.IntStream.range(0, offer.sessions())
                    .mapToObj(index -> new SessionMessage(index, Message.SESSION_PURPOSE)).toList());
            return response(JSON.writeValueAsString(outcome));
        });

        var env = new MockEnvironment();
        env.setActiveProfiles("test");
        var gateway = new AiPersonalizationGateway(providers, JSON, env, mock(TrainingAiQuotaService.class),
                true, "synthetic-matrix", 1000, 1000, 100, 800000, BigDecimal.ONE, BigDecimal.ONE);
        var results = new ArrayList<ResultRow>();
        try {
            var ai = new ControlledAiPersonalizationService(engine, ranker, gateway);
            for (var row : profiles(registry)) {
                long time = System.nanoTime();
                var javaPlan = engine.generate(row.context());
                double javaMs = ms(time);
                time = System.nanoTime();
                var personalized = ai.personalize(row.context(), javaPlan, Style.CONCISE, true, true);
                double personalizedMs = ms(time);
                if (javaPlan.plan() != null) {
                    assertNotNull(engine.validateManual(row.context(), personalized.prescription().plan()).plan());
                } else {
                    assertEquals(0, personalized.metrics().attempts());
                }
                results.add(new ResultRow(row, legacy(row, fixture), summarize(row, javaPlan, javaMs),
                        summarize(row, personalized.prescription(), personalizedMs), personalized.metrics(),
                        new AidResult(personalized.state().name(), personalized.reason() == null ? null : personalized.reason().name(),
                                personalized.accepted().size()), row.context().readiness().screening().name()));
            }
        } finally {
            gateway.shutdown();
        }

        assertEquals(35, results.size());
        assertTrue(results.stream().anyMatch(row -> row.java().plan() != null));
        assertTrue(results.stream().anyMatch(row -> row.ai().replacements() > 0));
        assertTrue(results.stream().anyMatch(row -> row.java().plan() == null));
        Files.createDirectories(Path.of("target"));
        JSON.findAndRegisterModules().writerWithDefaultPrettyPrinter().writeValue(
                Path.of("target", "training-readiness-matrix.json").toFile(), results);
        System.out.println("READINESS_MATRIX " + results.size());
    }

    @Test
    void fivePreparedProfilesDev() throws Exception {
        var registry = new ProtocolRegistry();
        var engine = fixtureEngine(registry);
        writePhaseExamples(registry,engine);
    }

    private PrescriptionOrchestrator fixtureEngine(ProtocolRegistry registry) {
        var baselinePolicy = new PrescriptionPolicy("readiness-fixture", "25,20,20,15,10,5,5", 8, 12, 12, "3,4,2", "85,95,80");
        var metadata = mock(ExerciseCatalogMetadataRepository.class);
        var inventory = mock(ExerciseRepository.class);
        var fixture = catalogueFixture();
        when(metadata.findAllByStateOrderByExerciseId(ExerciseCatalogMetadata.State.VERIFIED)).thenReturn(fixture);
        when(metadata.findAllById(any())).thenReturn(fixture);
        when(inventory.findAllById(any())).thenReturn(fixture.stream().map(row ->
                Exercises.builder().id(row.getExerciseId()).name("SYNTHETIC-" + row.getExerciseId()).build()).toList());
        var opt = new OptPhasePolicy(registry, metadata);
        var eligible = new ExerciseEligibilityFilter(metadata, inventory);
        var duration = new SessionDurationCalculator();
        var volume = new MuscleVolumeCalculator();
        var ranker = new ExerciseRanker(baselinePolicy);
        var validator = new PrescriptionValidator(opt, baselinePolicy, duration, volume);
        var engine = new PrescriptionOrchestrator(registry, opt, eligible,
                new WeeklyPrescriptionPlanner(ranker, duration, volume, validator, baselinePolicy), validator, duration, volume);

        return engine;
    }

    @Test
    void commercialScenariosWithIsolatedCatalogue() {
        var registry = new ProtocolRegistry();
        var engine = fixtureEngine(registry);
        var scenarios = List.of("hypertrophy","max-strength","fat-loss-conditioning","beginner","home");
        for (String scenario : scenarios) {
            var phase = switch(scenario) {
                case "hypertrophy" -> 3;
                case "max-strength" -> 4;
                default -> 1;
            };
            var base = profiles(registry).stream().filter(r->r.profile().equals("SYNTH-P"+phase+"-3"))
                    .findFirst().orElseThrow().context();
            boolean beginner = scenario.equals("beginner");
            var readiness = phase == 1 ? new Readiness(Screening.CLEARED,
                    scenario.equals("fat-loss-conditioning") ? Goal.ENDURANCE : Goal.GENERAL_FITNESS,
                    Set.of(Preparation.FOUNDATIONAL_CONTROL), Capacity.INDEPENDENT, List.of()) : base.readiness();
            var ctx = new Context(base.protocolId(),readiness,beginner ? Level.LOW : base.experience(),
                    Recovery.NORMAL,scenario.equals("home") ? Set.of() : base.equipment(),
                    Set.of(),base.availability(),Set.of(),Set.of(),Map.of(),Set.of());
            var result = engine.generate(ctx);
            assertNotNull(result.plan(),scenario+result.issues());
            assertEquals(3,result.plan().sessions().size(),scenario);
            assertTrue(result.sessionSeconds().values().stream().allMatch(t->t<=2700),scenario);
        }
    }

    private void writePhaseExamples(ProtocolRegistry registry, PrescriptionOrchestrator engine) throws Exception {
        var examples = new java.util.LinkedHashMap<String,Object>();
        for (var row : profiles(registry)) {
            if (!row.profile().endsWith("-3")) continue;
            var result = engine.generate(row.context());
            assertNotNull(result.plan(), row.profile() + result.issues());
            assertFalse(result.muscleVolume().isEmpty());
            assertTrue(result.sessionSeconds().values().stream().allMatch(n -> n <= row.minutes()*60));
            if (row.profile().equals("SYNTH-P1-3")) {
                assertTrue(result.muscleVolume().containsKey(Muscle.QUADRICEPS));
                for (var session : result.plan().sessions()) assertTrue(session.blocks().size() <= 4);
            }
            examples.put(row.profile(), Map.of("profile",row,"prescription",result));
        }
        assertEquals(5, examples.size());
        JSON.writerWithDefaultPrettyPrinter().writeValue(new java.io.File("target/five-prepared-dev.json"),examples);
    }
    private static List<Row> profiles(ProtocolRegistry registry) {
        var rows = new ArrayList<Row>();
        for (int phase = 0; phase < registry.rules().size(); phase++) {
            var rule = registry.rules().get(phase);
            for (int index = 0; index < 7; index++) {
                int age = AGES[index];
                int days = index + 1;
                int minutes = DURATIONS[(index + phase) % 7];
                boolean sedentary = index == 0 || index == 6;
                var capacity = index == 3 && phase % 2 == 0 ? Capacity.NEEDS_ADAPTATION
                        : index == 6 ? Capacity.NEEDS_SUPERVISION : Capacity.INDEPENDENT;
                var screening = age < 18 || index == 6 ? Screening.REVIEW_REQUIRED : Screening.CLEARED;
                var gear = index % 3 == 0 ? Set.<Equipment>of() : index % 3 == 1
                        ? Set.of(Equipment.DUMBBELL) : Set.of(Equipment.DUMBBELL, Equipment.BARBELL, Equipment.BENCH, Equipment.CABLE);
                var experience = index % 3 == 0 ? Level.LOW : index % 3 == 1 ? Level.MODERATE : Level.HIGH;
                var goal = rule.goals().stream().sorted().skip(index % rule.goals().size()).findFirst().orElseThrow();
                var readiness = new Readiness(screening, goal, sedentary ? Set.of(Preparation.FOUNDATIONAL_CONTROL)
                        : EnumSet.allOf(Preparation.class), capacity, sedentary ? List.of()
                        : List.of(new Observation(true, true, true), new Observation(true, true, true)));
                var availability = Arrays.stream(DayOfWeek.values()).sorted(Comparator.comparingInt(day ->
                        List.of(1, 4, 2, 5, 3, 6, 7).indexOf(day.getValue()))).limit(days)
                        .map(day -> new Availability(day, minutes)).toList();
                var context = new Context(rule.id(), readiness, experience, index == 4 ? Recovery.REDUCED : Recovery.NORMAL,
                        gear, index == 4 ? Set.of("FIXTURE_KNEE_LIMITATION") : Set.of(), availability, Set.of(), Set.of(8102L),
                        index == 2 ? Map.of(8101L, true) : Map.of(), Set.of(8103L, 8106L, 8109L, 8112L));
                rows.add(new Row("SYNTH-P" + (phase + 1) + "-" + days, age, days, minutes, context, sedentary));
            }
        }
        return rows;
    }

    private static List<ExerciseCatalogMetadata> catalogueFixture() {
        var rows = new ArrayList<ExerciseCatalogMetadata>();
        var main = List.of(Muscle.GLUTEALS, Muscle.PECTORALS, Muscle.LATISSIMUS_DORSI, Muscle.DELTOIDS);
        var secondary = List.of(Muscle.HAMSTRINGS, Muscle.TRICEPS, Muscle.BICEPS, Muscle.TRAPEZIUS);
        var patterns = List.of(Pattern.SQUAT, Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PUSH);
        for (int family = 0; family < 4; family++) {
            for (int variant = 0; variant < 3; variant++) {
                var row = new ExerciseCatalogMetadata(8101L + 3L * family + variant);
                row.setState(ExerciseCatalogMetadata.State.VERIFIED);
                row.setRevision(1);
                var restrictions = family == 0 ? Set.of(new Restriction("FIXTURE_KNEE_LIMITATION",
                        RestrictionAction.REQUIRE_PROFESSIONAL_REVIEW, "Synthetic only")) : Set.<Restriction>of();
                row.setMetadata(new ExerciseMetadata(family == 0 ? Set.of(Muscle.QUADRICEPS, Muscle.GLUTEALS) : Set.of(main.get(family)), Set.of(secondary.get(family)),
                        Set.of(patterns.get(family)), Set.of(Plane.SAGITTAL),
                        variant == 1 ? Set.of(Equipment.DUMBBELL) : Set.of(), Set.of(), Level.LOW,
                        variant == 0 ? Level.LOW : Level.HIGH, Level.LOW, Level.LOW,
                        variant == 1 ? Laterality.UNILATERAL : Laterality.BILATERAL,
                        Set.of(Contraction.CONCENTRIC, Contraction.ECCENTRIC), Articulation.MULTI_JOINT,
                        EnumSet.allOf(OptPhase.class), EnumSet.allOf(Goal.class), EnumSet.allOf(Level.class),
                        Set.of(Capacity.INDEPENDENT, Capacity.NEEDS_ADAPTATION), restrictions, Set.of(ProtocolRegistry.NASM_MODEL)));
                rows.add(row);
            }
        }
        return rows;
    }

    private static Legacy legacy(Row row, List<ExerciseCatalogMetadata> fixture) throws Exception {
        var videos = mock(ExerciseVideoService.class);
        var model = mock(ChatModel.class);
        var dictionary = Map.of("GERAL", fixture.stream().map(x -> "SYNTHETIC-" + x.getExerciseId()).toList());
        when(videos.getExerciseDictionary()).thenReturn(dictionary);
        int target = Math.max(6, row.minutes() / 7);
        var days = new ArrayList<TrainingDay>();
        for (int day = 0; day < row.days(); day++) {
            days.add(new TrainingDay("Synthetic day " + day, dictionary.get("GERAL").stream().limit(target)
                    .map(name -> TrainingExercise.builder().name(name).muscleGroup("GERAL").equipment("nenhum")
                            .sets("2").reps("12").tempo("4-2-1").rest("60s").rpe("5").build()).toList()));
        }
        when(model.call(any(Prompt.class))).thenReturn(response(JSON.writeValueAsString(
                TrainingPlanResponse.builder().plan(days).build())));
        var safety = new ClinicalEligibilityService();
        var legacy = new Training(model, JSON, videos, new TrainingValidator(videos), new TrainingPromptBuilder(), safety);
        var context = row.context();
        var profile = UserProfileRequest.builder().age(row.age()).heightCm(170.0).weightKg(70.0)
                .objective(context.readiness().goal().name()).frequencyPerWeek(row.days())
                .protocol(context.protocolId()).durationPerSession(row.minutes() + " min")
                .exerciseHistory(row.sedentary() ? "sedentary" : "advanced_2_5y")
                .clinicalScreening(new ClinicalScreening(!row.sedentary(),
                        context.readiness().screening() != Screening.CLEARED, !context.declaredConditions().isEmpty(),
                        context.readiness().capacity() == Capacity.INDEPENDENT ? ClinicalScreening.FunctionalCapacity.INDEPENDENT
                                : ClinicalScreening.FunctionalCapacity.NEEDS_ADAPTATION)).build();
        long start = System.nanoTime();
        try {
            new ProfileValidationService().validate(profile);
            var result = legacy.generateTrainingPlan(profile, List.of(), 1);
            return new Legacy("LEGACY_TECHNICALLY_ACCEPTED", result.getPlan(), result.getPlan().stream().map(d -> d.getExercises().size()).toList(),
                    result.getPlan().stream().map(d -> d.getExercises().size() * 2 * 12 * 7
                            + Math.max(0, d.getExercises().size() * 2 - 1) * 60 + 480).toList(),
                    "ELIMINATED_NO_VERIFIED_EXERCISE_REVISION_OR_WEEKLY_SAFETY", ms(start));
        } catch (com.aneto.registo_horas_service.planos.exception.ClinicalReviewRequiredException ex) {
            return new Legacy("REVIEW_REQUIRED", List.of(), List.of(), List.of(), "ELIMINATED", ms(start));
        } catch (IllegalArgumentException ex) {
            return new Legacy("PROFILE_OR_PROTOCOL_UNSUPPORTED", List.of(), List.of(), List.of(), "ELIMINATED", ms(start));
        } catch (RuntimeException ex) {
            return new Legacy("LEGACY_FIXTURE_REJECTED", List.of(), List.of(), List.of(), "ELIMINATED", ms(start));
        }
    }

    private static Modern summarize(Row row, Result plan, double elapsed) {
        if (plan.plan() == null) return new Modern(plan.status(), List.of(), Map.of(), Map.of(), List.of(),
                null, plan.issues(), null, elapsed);
        var counts = plan.plan().sessions().stream().map(day -> day.blocks().stream()
                .mapToInt(block -> block.items().size()).sum()).toList();
        // Internal coverage rubric, independent of clinical/scientific validity.
        int balanced = Math.min(15, plan.muscleVolume().size() * 2);
        int goal = plan.selection().isEmpty() ? 0 : (int) Math.round(20 * plan.selection().stream()
                .filter(item -> item.factors().stream().anyMatch(factor -> factor.evidence().equals("VERIFIED_GOAL_MATCH")))
                .count() / (double) plan.selection().size());
        int recovery = row.context().latestTolerated().isEmpty() ? 0 : 10;
        int score = goal + 20 + balanced + 15 + 15 + recovery + 5;
        return new Modern(plan.status(), counts, plan.sessionSeconds(), plan.muscleVolume(), plan.selection(),
                plan.plan(), plan.issues(), score, elapsed);
    }

    private static ChatResponse response(String message) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(message))),
                ChatResponseMetadata.builder().withModel("synthetic-matrix").withUsage(new DefaultUsage(11L, 7L)).build());
    }

    private static double ms(long start) { return (System.nanoTime() - start) / 1_000_000.0; }
}
