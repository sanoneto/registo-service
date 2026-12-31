package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.*;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.ExerciseDose;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Observation;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Readiness;
import com.aneto.registo_horas_service.planos.service.OptPhasePolicy.Screening;
import com.aneto.registo_horas_service.planos.service.ProtocolRegistry.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.DayOfWeek;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IntelligentPrescriptionTest {
    @Test
    void moreAvailableDaysThanRequested() {
        fixtures(generalFixtures());
        var c = general(45, 5);
        assertEquals(5, c.requestedDays());
        var selected = new Context(c.protocolId(), c.readiness(), c.experience(), c.recovery(), c.equipment(),
                c.declaredConditions(), c.availability(), c.requiredPatterns(), c.preferredIds(),
                c.latestTolerated(), c.observedPowerVariants(), 2);
        var result = engine.generate(selected);
        assertEquals("VALIDATED_PREVIEW", result.status(), result.issues().toString());
        assertEquals(2, result.plan().sessions().size());
        assertTrue(TrainingQuality.guidance(selected, result).contains("5 dias disponíveis"));
    }
    private final ProtocolRegistry registry = new ProtocolRegistry();
    private final PrescriptionPolicy policy = new PrescriptionPolicy("fixture-policy", "25,20,20,15,10,5,5", 8, 12, 10, "3,4,2", "85,95,80");
    private final ExerciseCatalogMetadataRepository catalogue = mock(ExerciseCatalogMetadataRepository.class);
    private final ExerciseRepository exercises = mock(ExerciseRepository.class);
    private final SessionDurationCalculator duration = new SessionDurationCalculator();
    private final MuscleVolumeCalculator volume = new MuscleVolumeCalculator();
    private final OptPhasePolicy opt = new OptPhasePolicy(registry, catalogue);
    private final PrescriptionValidator validator = new PrescriptionValidator(opt, policy, duration, volume);
    private final ExerciseEligibilityFilter eligibility = new ExerciseEligibilityFilter(catalogue, exercises);
    private final ExerciseRanker ranker = new ExerciseRanker(policy);
    private final PrescriptionOrchestrator engine = new PrescriptionOrchestrator(registry, opt, eligibility,
            new WeeklyPrescriptionPlanner(ranker, duration, volume, validator, policy), validator, duration, volume);


    @Test
    void exportsSyntheticDevReviewPlan() throws Exception {
        fixtures(generalFixtures());
        var context = general(30, 2);
        var result = engine.generate(context);
        assertEquals("VALIDATED_PREVIEW", result.status(), result.issues().toString());
        assertEquals("VALIDATED_PREVIEW", engine.validateManual(context, result.plan()).status());
        var target = java.nio.file.Path.of("target", "phase71-synthetic-plan.json");
        var mapper = new ObjectMapper();
        mapper.writerWithDefaultPrettyPrinter().writeValue(target.toFile(),
                Map.of("syntheticOnly", true, "context", context, "result", result));
    }
    @ParameterizedTest
    @ValueSource(ints = {20, 30, 45, 60, 90})
    void generatesWithinEachTimeBudget(int minutes) {
        fixtures(generalFixtures());
        var context = general(minutes, 3);
        var result = engine.generate(context);
        assertEquals("VALIDATED_PREVIEW", result.status(), result.issues().toString());
        assertTrue(result.sessionSeconds().values().stream().allMatch(seconds -> seconds <= minutes * 60));
        assertEquals(result, engine.generate(context));
        assertEquals("VALIDATED_PREVIEW", engine.validateManual(context, result.plan()).status());
        assertTrue(result.selection().stream().flatMap(item -> item.factors().stream())
                .anyMatch(factor -> factor.evidence().equals("HISTORY_UNAVAILABLE")));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7})
    void usesAvailableDaysWithoutForcingAProtocolIncompatibleFrequency(int available) {
        fixtures(generalFixtures());
        var result = engine.generate(general(45, available));
        if (available == 1) {
            assertEquals(List.of("INSUFFICIENT_AVAILABLE_DAYS"), result.issues());
            assertNull(result.plan());
        } else {
            assertEquals(Math.min(3, available), result.plan().sessions().size());
            assertEquals("VALIDATED_PREVIEW", result.status());
        }
    }

    @Test
    void refusesUnverifiedExercisesAndInsufficientEquipmentOrReadiness() {
        var row = row(1001L, Pattern.SQUAT, Muscle.GLUTEALS, Level.LOW, Set.of(Equipment.DUMBBELL), Laterality.BILATERAL);
        var context = general(30, 2);
        row.setState(State.PROPOSED);
        fixtures(List.of(row));
        assertEquals(List.of("INSUFFICIENT_ELIGIBLE_EXERCISES"), engine.generate(context).issues());
        row.setState(State.VERIFIED);
        assertEquals(List.of("INSUFFICIENT_ELIGIBLE_EXERCISES"), engine.generate(context).issues());
        var unready = new Context(context.protocolId(),
                new Readiness(Screening.INCOMPLETE, Goal.GENERAL_FITNESS, Set.of(), Capacity.NEEDS_SUPERVISION, List.of()),
                context.experience(), context.recovery(), context.equipment(), Set.of(), context.availability(),
                Set.of(), Set.of(), Map.of(), Set.of());
        assertEquals(List.of("SCREENING_REQUIRES_REVIEW"), engine.generate(unready).issues());
    }

    @Test
    void validatesOptPairsAndRejectsRemovingOneRole() {
        fixtures(List.of(
                row(1001L, Pattern.SQUAT, Muscle.GLUTEALS, Level.LOW, Set.of(), Laterality.BILATERAL),
                row(1002L, Pattern.SQUAT, Muscle.GLUTEALS, Level.HIGH, Set.of(), Laterality.UNILATERAL)));
        var context = context("nasm_resistencia_forca", Goal.ENDURANCE, Level.MODERATE, 45, 2, Set.of(), Set.of());
        var result = engine.generate(context);
        assertEquals("VALIDATED_PREVIEW", result.status(), result.issues().toString());
        var block = result.plan().sessions().getFirst().blocks().getFirst();
        assertEquals(List.of(Role.STRENGTH, Role.STABILITY), block.items().stream().map(item -> item.dose().role()).toList());
        var changed = new Block(Purpose.WORK, List.of(block.items().getFirst()), 0, block.restAfterRoundSeconds());
        assertTrue(engine.validateManual(context, changeFirst(result.plan(), changed)).issues().stream()
                .anyMatch(reason -> reason.endsWith("INVALID_EXERCISE_SEQUENCE_LENGTH")));

        var power = context("nasm_potencia", Goal.POWER, Level.HIGH, 60, 2, Set.of(), Set.of(1002L));
        var powerResult = engine.generate(power);
        assertEquals("INSUFFICIENT_ELIGIBILITY", powerResult.status());
        assertNull(powerResult.plan()); // 2 pairs per week would exceed the synthetic muscle volume ceiling.
        var higherVolumePolicy = new PrescriptionPolicy("fixture-cap", "25,20,20,15,10,5,5", 8, 12, 15, "3,4,2", "85,95,80");
        var adaptedValidator = new PrescriptionValidator(opt, higherVolumePolicy, duration, volume);
        var adapted = new PrescriptionOrchestrator(registry, opt, eligibility,
                new WeeklyPrescriptionPlanner(ranker, duration, volume, adaptedValidator, higherVolumePolicy),
                adaptedValidator, duration, volume).generate(power);
        assertEquals("VALIDATED_PREVIEW", adapted.status(), adapted.issues().toString());
        assertEquals(Role.POWER, adapted.plan().sessions().getFirst().blocks().getFirst().items().getLast().dose().role());
    }

    @Test
    void manualEditsRevalidateRevisionAndConfiguredVolumeCaps() {
        fixtures(generalFixtures());
        var context = general(90, 2);
        var result = engine.generate(context);
        var original = result.plan().sessions().getFirst().blocks().getFirst();
        var dose = original.items().getFirst().dose();
        var stale = new ExerciseDose(dose.exerciseId(), dose.catalogRevision() + 1, dose.role(), 1, 12,
                dose.tempo(), dose.percent1rm(), false);
        var change = new Block(Purpose.WORK, List.of(new Item(stale, 0)), 0, 60);
        assertTrue(engine.validateManual(context, changeFirst(result.plan(), change)).issues().stream()
                .anyMatch(reason -> reason.startsWith("EXERCISE_NOT_ELIGIBLE_OR_REVISION_CHANGED")));
        var capped = new PrescriptionPolicy("small-muscle-cap", "25,20,20,15,10,5,5", 1, 12, 10, "3,4,2", "85,95,80");
        var cappedValidator = new PrescriptionValidator(opt, capped, duration, volume);
        var lowerPolicy = new Plan(result.plan().protocolVersion(), capped.version, result.plan().sessions());
        var all = eligibility.eligible(context, registry.require(context.protocolId()));
        assertTrue(cappedValidator.validate(context, lowerPolicy, registry.require(context.protocolId()), all).stream()
                .anyMatch(issue -> issue.startsWith("MUSCLE_VOLUME_EXCEEDED")));
    }

    @Test
    void accountsForUnilateralHoldsRecoveryAndDifferentTypesOfVolume() {
        var early = row(1001L, Pattern.SQUAT, Muscle.GLUTEALS, Level.LOW, Set.of(), Laterality.UNILATERAL);
        var second = row(1002L, Pattern.SQUAT, Muscle.GLUTEALS, Level.HIGH, Set.of(), Laterality.BILATERAL);
        fixtures(List.of(early, second));
        var context = general(45, 2);
        var candidates = eligibility.eligible(context, registry.require(context.protocolId()));
        var warmUp = new Block(Purpose.WARM_UP, List.of(new Item(
                new ExerciseDose(1001, 4, Role.CONTROL, 1, 2, Tempo.CONTROLLED_421, null, false), 15)), 0, 10);
        var work = new Block(Purpose.WORK, List.of(
                new Item(new ExerciseDose(1001, 4, Role.STRENGTH, 2, 8, Tempo.CONTROLLED_202, 70, false), 0),
                new Item(new ExerciseDose(1002, 4, Role.STABILITY, 2, 8, Tempo.CONTROLLED_421, 50, false), 0)), 0, 60);
        var session = new Session(DayOfWeek.MONDAY, List.of(warmUp, work));
        var actual = duration.calculate(session, candidates);
        assertEquals(new Duration(300, 70, 90, 300, 180), actual);
        var counts = volume.calculate(List.of(session), candidates);
        assertEquals(new Counts(4, 0), counts.get(Muscle.GLUTEALS).byPurpose().get(Purpose.WORK));
        assertEquals(new Counts(1, 0), counts.get(Muscle.GLUTEALS).byPurpose().get(Purpose.WARM_UP));
        assertEquals(new Counts(0, 4), counts.get(Muscle.CALVES).byPurpose().get(Purpose.WORK));
        assertEquals(1, counts.get(Muscle.CALVES).indirectWorkDays());
    }

    @Test
    void independentSyntheticProfilesAndLegacyPlanShape() throws Exception {
        fixtures(generalFixtures());
        record SyntheticProfile(int age, Context context) {}
        var younger = new SyntheticProfile(28, general(20, 2));
        var older = new SyntheticProfile(68, general(20, 2));
        assertEquals(engine.generate(younger.context()), engine.generate(older.context()));
        var experienced = new SyntheticProfile(46, context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 45, 3, Set.of(), Set.of()));
        var first = engine.generate(younger.context());
        var second = engine.generate(experienced.context());
        assertEquals("VALIDATED_PREVIEW", second.status(), second.issues().toString());
        var mapper = new ObjectMapper();
        var legacy = mapper.readValue("""
                {"name":"Fixture legado","sets":"3","reps":"8-12","tempo":"2-0-2","rest":"60s"}
                """, TrainingExercise.class);
        assertEquals("8-12", legacy.getReps());
        assertEquals("60s", legacy.getRest());
        var summaries = List.of(first, second).stream().map(result -> Map.of(
                "seconds", result.sessionSeconds(), "duration", result.sessionDuration(), "volume", result.muscleVolume(), "selection", result.selection())).toList();
        System.out.println("PRESCRIPTION_SYNTHETIC_EXAMPLES " + Base64.getEncoder()
                .encodeToString(mapper.writeValueAsBytes(summaries)));
    }

    @Test
    void clinicalRestrictionsAndFunctionalCapacityCannotBeOffsetByRanking() {
        var restricted = row(1100, Pattern.SQUAT, Muscle.GLUTEALS, Level.LOW, Set.of(), Laterality.BILATERAL,
                Set.of(new Restriction("FIXTURE_LIMIT", RestrictionAction.REQUIRE_PROFESSIONAL_REVIEW, "Synthetic restriction")),
                Set.of(Capacity.INDEPENDENT));
        var adaptedOnly = row(1101, Pattern.SQUAT, Muscle.GLUTEALS, Level.LOW, Set.of(), Laterality.BILATERAL,
                Set.of(), Set.of(Capacity.NEEDS_ADAPTATION));
        fixtures(List.of(restricted, adaptedOnly));
        var baseline = general(30, 2);
        var context = new Context(baseline.protocolId(), baseline.readiness(), baseline.experience(), baseline.recovery(),
                baseline.equipment(), Set.of("FIXTURE_LIMIT"), baseline.availability(), Set.of(), Set.of(1100L, 1101L),
                Map.of(1100L, true, 1101L, true), Set.of());
        assertEquals(List.of("INSUFFICIENT_ELIGIBLE_EXERCISES"), engine.generate(context).issues());
    }

    @Test
    void coreIsSeparateAndCannotBeRedosedOrReplaceMissingWork() {
        var core = row(71, Pattern.ANTI_EXTENSION, Muscle.ABDOMINALS, Level.MODERATE, Set.of(), Laterality.ALTERNATING);
        core.setRevision(1);
        var m = core.getMetadata();
        core.setMetadata(new ExerciseMetadata(m.primaryMuscles(), m.secondaryMuscles(), m.patterns(), m.planes(),
                m.equipment(), m.alternativeEquipment(), m.difficulty(), m.stabilityDemand(), m.motorControlDemand(),
                m.impact(), m.laterality(), m.contractions(), m.articulation(), Set.of(OptPhase.STABILIZATION_ENDURANCE),
                m.goals(), m.experience(), m.functionalCapacity(), m.restrictions(), m.references()));
        var ctx = context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 60, 2, Set.of(), Set.of());
        fixtures(List.of(core));
        assertNull(engine.generate(ctx).plan());
        var rows = new ArrayList<>(generalFixtures().subList(0, 3));
        rows.add(core);
        fixtures(rows);
        var result = engine.generate(ctx);
        assertNotNull(result.plan(), result.issues().toString());
        var day = result.plan().sessions().getFirst();
        var last = day.blocks().getLast();
        assertEquals(Purpose.CORE, last.purpose());
        assertNull(last.items().getFirst().dose().percent1rm());
        assertEquals(6,last.items().getFirst().dose().reps());
        var bad = new Block(Purpose.CORE,last.items(),0,0);
        assertNull(engine.validateManual(ctx,changeFirst(result.plan(),bad)).plan());
        core.setRevision(2);
        assertNull(engine.validateManual(ctx,result.plan()).plan());
    }

    @Test
    void preparationPreservesDoseAndCapsTimeEvenAtShortBudgets() {
        fixtures(generalFixtures());
        for(int minutes : List.of(30,60)) {
            var c=general(minutes,2);
            var baseline=engine.generate(c);
            var prepared=SessionDurationCalculator.prepare(c,baseline);
            var validated=engine.validateManual(c,prepared);
            assertNotNull(validated.plan());
            assertEquals(baseline.muscleVolume(),validated.muscleVolume());
            var layout=new WeekComposition(c,registry.require(c.protocolId()),engine.currentCandidates(c),validator,duration,95);
            for(var raw:baseline.plan().sessions())
                assertEquals(validated.sessionSeconds().get(raw.day()).intValue(),layout.prepared(raw));
            for(var s:prepared.sessions()) {
                var old=baseline.sessionDuration().get(s.day());
                var now=validated.sessionDuration().get(s.day());
                assertEquals(old.restSeconds(),now.restSeconds());
                assertEquals(old.workSeconds(),now.workSeconds());
                assertTrue(now.totalSeconds()<=minutes*60);
                assertTrue(now.totalSeconds()>=old.totalSeconds());
                assertEquals(old.approachExercises(),now.approachExercises());
            }
        }
    }

    @Test
    void singleDayNeedsExplicitPreferenceAndPreservesRecoveryCaps() {
        fixtures(generalFixtures());
        var c=general(45,1);
        var single=new Context(c.protocolId(), c.readiness(), c.experience(), c.recovery(), c.equipment(),
                c.declaredConditions(),c.availability(),c.requiredPatterns(),c.preferredIds(),Map.of(),Set.of(),1);
        assertEquals(1,engine.generate(single).plan().sessions().size());
        var expanded=new PrescriptionPolicy("fixture-policy","25,20,20,15,10,5,5",8,12,10,"3,7,2","85,95,80");
        assertTrue(expanded.acceptsVersion(policy.version,4));
        assertFalse(expanded.acceptsVersion(policy.version,5));
        assertFalse(expanded.acceptsVersion("unrelated",2));
    }

    @Test
    void refusesAdjacentHeavyExposureAcrossWeekBoundary() {
        var ctx = context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 60, 2, Set.of(), Set.of());
        fixtures(List.of(row(123, Pattern.SQUAT, Muscle.QUADRICEPS, Level.LOW, Set.of(), Laterality.BILATERAL)));
        var adjacent = new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),ctx.equipment(),
                Set.of(), List.of(new Availability(DayOfWeek.SUNDAY,60),new Availability(DayOfWeek.MONDAY,60)),
                Set.of(),Set.of(),Map.of(),Set.of());
        assertNull(engine.generate(adjacent).plan());
        assertNotNull(engine.generate(ctx).plan());
    }
    @Test
    void reducedRecoveryPrefersSpacedDaysAndReportsMissingHinge() {
        var ctx = context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 45, 3, Set.of(), Set.of());
        var exercisesForSplit = new ArrayList<>(generalFixtures().subList(0,3));
        exercisesForSplit.add(row(1157,Pattern.VERTICAL_PUSH,Muscle.DELTOIDS,Level.MODERATE,Set.of(),Laterality.BILATERAL));
        fixtures(exercisesForSplit);
        var limited = new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),Recovery.REDUCED,Set.of(),
                Set.of(),List.of(new Availability(DayOfWeek.MONDAY,45),new Availability(DayOfWeek.TUESDAY,45),
                new Availability(DayOfWeek.THURSDAY,45)),Set.of(),Set.of(),Map.of(),Set.of());
        var result = engine.generate(limited);
        assertEquals(Set.of(DayOfWeek.MONDAY,DayOfWeek.THURSDAY),result.sessionSeconds().keySet());
        for (var session : result.plan().sessions()) assertEquals(1, session.blocks().stream()
                .flatMap(b -> b.items().stream()).filter(i -> Set.of(1002L,1157L).contains(i.dose().exerciseId())).count());
        assertTrue(TrainingQuality.assess(result,engine.currentCandidates(limited)).gaps().contains("MISSING_HINGE"));
    }
    @Test
    void devCatalogRestrictsSelectionAndRevalidationWithoutDeletingFixtures() {
        fixtures(generalFixtures());
        var ctx = general(45, 3);
        var original = engine.generate(ctx);
        assertNotNull(original.plan());
        eligibility.restrictCatalogue("37,44,79");
        assertTrue(engine.currentCandidates(ctx).isEmpty());
        assertNull(engine.generate(ctx).plan());
        assertNull(engine.validateManual(ctx,original.plan()).plan());
        eligibility.restrictCatalogue("1001,1002");
        assertEquals(Set.of(1001L,1002L), engine.currentCandidates(ctx).keySet());
    }
    private Plan changeFirst(Plan original, Block block) {
        var sessions = new ArrayList<>(original.sessions());
        var day = sessions.getFirst();
        var blocks = new ArrayList<>(day.blocks());
        blocks.set(0, block);
        sessions.set(0, new Session(day.day(), blocks));
        return new Plan(original.protocolVersion(), original.policyVersion(), sessions);
    }

    @Test
    void v1RecoveryReadinessAndEffort() {
        var ctx = context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 90, 3, Set.of(Equipment.MACHINE), Set.of());
        assertTrue(TrainingQuality.v1Profile(ctx));
        assertFalse(TrainingQuality.v1Profile(general(45, 2)));
        var effort = new Context(ctx.protocolId(), ctx.readiness(), ctx.experience(), Recovery.NORMAL,
                ctx.equipment(), Set.of(), ctx.availability(), Set.of(), Set.of(), Map.of(), Set.of(), 3, Set.of(1001L));
        var rule = registry.require(ctx.protocolId());
        var fixture = new ExerciseEligibilityFilter.Candidate(1001, 4, "fixture", generalFixtures().getFirst().getMetadata());
        var limits = policy.limits(ctx, rule);
        assertTrue(TrainingQuality.dose(ctx, rule, fixture, limits).rest() < TrainingQuality.dose(effort, rule, fixture, limits).rest());
        assertEquals(rule.restAfterBlockSeconds().max(), TrainingQuality.dose(effort, rule, fixture, limits).rest());
        for (boolean recovered : List.of(false, true)) {
            var ready = new Readiness(Screening.CLEARED, Goal.HYPERTROPHY, ctx.readiness().observedPreparation(),
                    Capacity.INDEPENDENT, List.of(new Observation(true,true,recovered), new Observation(true,true,true)));
            var reduced = new Context(ctx.protocolId(), ready, Level.HIGH, Recovery.REDUCED, ctx.equipment(),
                    Set.of(), ctx.availability(), Set.of(), Set.of(), Map.of(), Set.of());
            assertTrue(TrainingQuality.v1Profile(reduced));
            for (long id : List.of(44L,49L,150L)) assertEquals(recovered, ExerciseEligibilityFilter.technicalReadiness(id, reduced));
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="hybrid.catalog",matches=".+")
    void verifiedDevMatrix() throws Exception {
        var mapper = new ObjectMapper();
        var rows = new ArrayList<ExerciseCatalogMetadata>();
        var names = new HashMap<Long,String>();
        for (var entry : mapper.readTree(java.nio.file.Path.of(System.getProperty("hybrid.catalog")).toFile())) {
            var row = new ExerciseCatalogMetadata();
            row.setExerciseId(entry.path("id").asLong());
            row.setRevision(entry.path("revision").asLong());
            row.setMetadata(mapper.treeToValue(entry.path("metadata"), ExerciseMetadata.class));
            row.setState(State.VERIFIED);
            names.put(row.getExerciseId(), entry.path("name").asText());
            rows.add(row);
        }
        assertFalse(rows.isEmpty());
        String url = System.getProperty("hybrid.pg.url","");
        assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/hybrid_engine_test"));
        try (var db = new org.hibernate.cfg.Configuration()
                .addAnnotatedClass(Exercises.class).addAnnotatedClass(ExerciseCatalogMetadata.class).addAnnotatedClass(PlanoDados.class)
                .setProperty("hibernate.connection.url",url)
                .setProperty("hibernate.connection.username","training_test")
                .setProperty("hibernate.connection.password","training_local_test")
                .setProperty("hibernate.hbm2ddl.create_namespaces","true")
                .setProperty("hibernate.hbm2ddl.auto","create-drop").buildSessionFactory()) {
            db.inTransaction(session -> {
                for (var row : rows) {
                    session.createNativeMutationQuery("insert into registos.exercises(id, name, video_url, archived) values (:id,:name,'',false)")
                            .setParameter("id",row.getExerciseId()).setParameter("name",names.get(row.getExerciseId())).executeUpdate();
                    session.persist(row);
                }
            });
            try (var session = db.openSession()) {
                var repos = new org.springframework.data.jpa.repository.support.JpaRepositoryFactory(session);
                var catalogue = repos.getRepository(ExerciseCatalogMetadataRepository.class);
                var exercises = repos.getRepository(ExerciseRepository.class);
                var opt = new OptPhasePolicy(registry,catalogue);
                var eligibility = new ExerciseEligibilityFilter(catalogue,exercises);
                var limits = new PrescriptionPolicy("proact-prescription-v1", "25,20,20,15,10,5,5", 8,12,10,"3,7,2","85,95,80");
                var validator = new PrescriptionValidator(opt,limits,duration,volume);
                var planner = new WeeklyPrescriptionPlanner(new ExerciseRanker(limits),duration,volume,validator,limits);
                var engine = new PrescriptionOrchestrator(registry,opt,eligibility,planner,validator,duration,volume);
                var policy = new HybridTrainingPolicy();
                org.springframework.test.util.ReflectionTestUtils.setField(engine, "hybrid", policy);
                org.springframework.test.util.ReflectionTestUtils.setField(eligibility, "hybrid", policy);
                assertTrue(engine.currentCandidates(general(75,3)).isEmpty());
                eligibility.restrictCatalogue(rows.stream().map(row -> row.getExerciseId().toString())
                        .collect(java.util.stream.Collectors.joining(",")));
                runMatrix(engine,policy,mapper);
                if (Boolean.getBoolean("training.simulateCoverage")) {
                    var report = new ArrayList<String>();
                    for (var rule : registry.rules()) {
                        var ids = switch (rule.phase()) {
                            case STABILIZATION_ENDURANCE -> List.of(79L,136L,177L,243L,55L);
                            case MAXIMAL_STRENGTH -> List.of(44L,57L,48L,243L);
                            default -> List.<Long>of();
                        };
                        if (ids.isEmpty()) continue;
                        var originals = new LinkedHashMap<ExerciseCatalogMetadata,ExerciseMetadata>();
                        try {
                            for (long id : ids) {
                                var row = session.find(ExerciseCatalogMetadata.class,id);
                                var original = row.getMetadata();
                                originals.put(row,original);
                                assertTrue(original.eligibilityExtensions().isEmpty());
                                var copy = mapper.valueToTree(original);
                                ((com.fasterxml.jackson.databind.node.ObjectNode)copy).putArray("eligibilityExtensions")
                                        .addObject().put("phase",rule.phase().name()).put("level","HIGH");
                                row.setMetadata(mapper.treeToValue(copy,ExerciseMetadata.class));
                            }
                            for (var goal : new TreeSet<>(rule.goals())) {
                                var trial = mainBudget(context(rule.id(),goal,Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of()),75);
                                var generated = engine.generate(trial);
                                report.add(rule.phase()+" "+goal+" "+generated.status()+" "+generated.issues());
                                if (generated.plan()!=null) {
                                    var checked = engine.validateManual(trial,SessionDurationCalculator.prepare(trial,generated));
                                    assertNotNull(checked.plan(),checked.issues().toString());
                                    report.add(checked.sessionSeconds().toString());
                                }
                            }
                        } finally {
                            originals.forEach(ExerciseCatalogMetadata::setMetadata);
                        }
                    }
                    assertTrue(report.size()>=5);
                    java.nio.file.Files.write(java.nio.file.Path.of("target/simulation-only-coverage.txt"),report);
                }
                if (Boolean.getBoolean("training.simulatePair")) {
                    var row = session.find(ExerciseCatalogMetadata.class,150L);
                    var original = row.getMetadata();
                    var copy = mapper.valueToTree(original);
                    assertTrue(original.eligibilityExtensions().isEmpty());
                    ((com.fasterxml.jackson.databind.node.ObjectNode)copy).putArray("eligibilityExtensions")
                            .addObject().put("phase","STRENGTH_ENDURANCE").put("level","HIGH");
                    var results = new ArrayList<String>();
                    try {
                        row.setMetadata(mapper.treeToValue(copy,ExerciseMetadata.class));
                        for (var goal : List.of(Goal.ENDURANCE,Goal.STRENGTH,Goal.GENERAL_FITNESS)) {
                            var trial = context("nasm_resistencia_forca",goal,Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of());
                            var generated = engine.generate(trial);
                            results.add(goal+" "+generated.status()+" "+generated.issues());
                            if (generated.plan()!=null)
                                assertNotNull(engine.validateManual(trial, generated.plan()).plan());
                        }
                    } finally {
                        row.setMetadata(original);
                    }
                    java.nio.file.Files.write(java.nio.file.Path.of("target/simulation-only-pair.txt"),results);
                }
                verifyWeeklyCatalog(engine, "weekly-matrix");
                var progression = new TrainingProgressionService(null, new RecoveryPolicy(), new ProgressionPolicy("test",2,2),
                        new PhaseTransitionService(registry,opt),registry,engine,eligibility,catalogue);
                org.springframework.test.util.ReflectionTestUtils.setField(progression,"hybrid",policy);
                var ctx = context("nasm_estabilizacao",Goal.GENERAL_FITNESS,Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of());
                var evaluation = progression.evaluateAuthorizedHistory(null,ctx,java.time.Instant.now(),List.of(),true);
                var result = evaluation.preview().prescription();
                assertNotNull(result.plan(),result.issues().toString());
                var review = policy.review(evaluation,registry.require(ctx.protocolId()),result,false,true,false);
                var response = TrainingPlanResponse.builder().hybridReview(review).deterministicPrescription(result).build();
                db.inTransaction(writer -> writer.persist(new PlanoDados("hybrid-test",mapper.valueToTree(response),null,"DEV")));
                var stored = session.find(PlanoDados.class,"hybrid-test");
                var reopened = mapper.treeToValue(stored.getDados(),TrainingPlanResponse.class);
                assertEquals(review,reopened.getHybridReview());
                assertEquals(result.plan(),reopened.getDeterministicPrescription().plan());
                assertEquals(result.sessionSeconds(),reopened.getDeterministicPrescription().sessionSeconds());
            }
        }
    }

    private void runMatrix(PrescriptionOrchestrator engine, HybridTrainingPolicy policy, ObjectMapper mapper) throws Exception {
        var review = new ArrayList<String>();
        var kits = List.of(Set.<Equipment>of(), Set.of(Equipment.MAT, Equipment.RESISTANCE_BAND),
                Set.of(Equipment.DUMBBELL, Equipment.BENCH), EnumSet.allOf(Equipment.class));
        var report = new ArrayList<String>();
        for (var rule : registry.rules()) for (var goal : new TreeSet<>(rule.goals()))
            for (var level : Level.values()) for (var kit : kits) {
                var ctx = context(rule.id(), goal, level, 75, 3, kit, Set.of());
                var result = engine.generate(ctx);
                if (level == Level.HIGH && kit.equals(EnumSet.allOf(Equipment.class))) {
                    var work = engine.currentCandidates(ctx).values().stream()
                            .filter(c -> !TrainingQuality.core(c.id(), c.metadata()))
                            .sorted(Comparator.comparingLong(ExerciseEligibilityFilter.Candidate::id)).toList();
                    review.add(rule.phase()+" "+goal+" "+result.issues());
                    for (var c : work) {
                        var m = c.metadata();
                        var pairs = rule.paired() ? work.stream()
                                .filter(b -> WeeklyPrescriptionPlanner.compatiblePair(c,b,rule,ctx))
                                .map(ExerciseEligibilityFilter.Candidate::id).toList() : List.of();
                        review.add(c.id()+" "+m.patterns()+" "+m.primaryMuscles()+" "+m.stabilityDemand()
                                +(rule.paired() ? " compatibleSeconds="+pairs : ""));
                    }
                }
                var outcome = result.status();
                if (result.plan() != null) {
                    var plan = policy.modulate(ctx, rule, RecoveryPolicy.State.READY, result.plan());
                    var check = engine.validateManual(ctx, plan);
                    assertNotNull(check.plan(), check.issues().toString());
                    assertTrue(check.sessionSeconds().values().stream().allMatch(v -> v <= 4500));
                    var quality = TrainingQuality.assess(check, engine.currentCandidates(ctx));
                    outcome = mapper.writeValueAsString(Map.of("plan",plan,"seconds",check.sessionSeconds(),"gaps",quality.gaps()));
                } else assertFalse(result.issues().isEmpty());
                report.add(rule.phase()+"|"+goal+"|"+level+"|"+kits.indexOf(kit)+"|"+result.status()+"|"+result.issues()+"|"+outcome);
            }
        java.nio.file.Files.write(java.nio.file.Path.of("target/hybrid-matrix.txt"), report);
        java.nio.file.Files.write(java.nio.file.Path.of("target/protocol-review.txt"), review);
    }

    @Test
    void hybridNeverIncreasesIntensityOrChangesTheOriginal() {
        var policy = new HybridTrainingPolicy();
        var ctx = context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,60,2,Set.of(),Set.of());
        var rule = registry.require(ctx.protocolId());
        var dose = new ExerciseDose(1001L, 1, Role.STRENGTH, 3, 10, Tempo.CONTROLLED_202, 80, false);
        var blocks = List.of(new Block(Purpose.WORK,List.of(new Item(dose,0)),0,75));
        var plan = new Plan(rule.version(),"test",ctx.availability().stream().map(a -> new Session(a.day(),blocks)).toList());
        var next = policy.modulate(ctx,rule,RecoveryPolicy.State.READY,plan);
        assertEquals(plan.sessions().getFirst(), next.sessions().getFirst());
        var lighter = next.sessions().getLast().blocks().getFirst().items().getFirst().dose();
        var same = new PhaseTransitionService.Decision("test",PhaseTransitionService.Action.MAINTAIN,rule.phase(),rule.phase(),List.of());
        assertTrue(policy.permitsIncrease(ctx,rule,RecoveryPolicy.State.READY,plan,same,1001));
        assertFalse(policy.permitsIncrease(ctx,rule,RecoveryPolicy.State.READY,next,same,1001));
        assertFalse(policy.permitsIncrease(ctx,rule,RecoveryPolicy.State.DELOAD,plan,same,1001));
        assertEquals(9,lighter.reps());
        assertEquals(75,lighter.percent1rm());
        assertEquals(10,plan.sessions().getLast().blocks().getFirst().items().getFirst().dose().reps());
        assertSame(plan, policy.modulate(ctx,rule,RecoveryPolicy.State.UNKNOWN,plan));
        assertEquals(HybridTrainingPolicy.Cycle.RECOVERY,policy.cycle(ctx,rule,RecoveryPolicy.State.DELOAD,2));
        assertEquals(HybridTrainingPolicy.Cycle.BLOCK,policy.cycle(ctx,registry.require("nasm_potencia"),RecoveryPolicy.State.READY,2));
    }

    @Test
    void reviewProtectsRecoveryAndSeparatesUnprescribedAerobicTime() {
        var ctx = general(45, 3);
        fixtures(generalFixtures());
        var two = new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),ctx.equipment(),
                ctx.declaredConditions(),ctx.availability(),ctx.requiredPatterns(),ctx.preferredIds(),
                ctx.latestTolerated(),ctx.observedPowerVariants(),2);
        var result = engine.generate(two);
        var policy = new HybridTrainingPolicy();
        for (var state : List.of(RecoveryPolicy.State.READY, RecoveryPolicy.State.DELOAD)) {
            var assessment = new RecoveryPolicy.Assessment("test",state,List.of(),0,Map.of(),null,null,0);
            var preview = new TrainingProgressionService.Preview(assessment,null,result,List.of(),false);
            var review = policy.review(new TrainingProgressionService.Evaluation(two,preview),
                    registry.require(ctx.protocolId()),result,false,true,false);
            assertTrue(review.progression().startsWith("Não aumentar"));
            assertEquals(state == RecoveryPolicy.State.READY,review.aerobic().contains("45 min disponíveis"));
        }
    }

    @Test
    void hybridCardioRequiresEvidenceAndRespectsEachSlot() {
        var ctx = general(45,3);
        var bike = new ExerciseEligibilityFilter.Candidate(5001,1,"DEV cycle",
                row(5001, Pattern.LOCOMOTION,Muscle.QUADRICEPS,Level.LOW,Set.of(Equipment.BIKE),Laterality.BILATERAL).getMetadata());
        var slot = new Availability(DayOfWeek.TUESDAY,20);
        assertTrue(HybridTrainingPolicy.aerobicDose(ctx,slot,List.of(bike)).contains("Não prescrever"));
        var unknown = context(ctx.protocolId(),Goal.GENERAL_FITNESS,Level.LOW,45,3,Set.of(Equipment.BIKE),Set.of());
        assertTrue(HybridTrainingPolicy.aerobicDose(unknown,slot,List.of(bike)).contains("Confirmar tolerância"));
        var ready = new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),unknown.equipment(),
                Set.of(),List.of(slot),Set.of(),Set.of(),Map.of(5001L,true),Set.of());
        assertTrue(HybridTrainingPolicy.aerobicDose(ready,slot,List.of(bike)).contains("Total 20 min"));
        assertTrue(HybridTrainingPolicy.aerobicDose(ready,new Availability(DayOfWeek.TUESDAY,90),List.of(bike)).contains("Total 30 min"));
    }

    @Test
    void hybridWeeklyDoseUsesRevalidationAndKeepsTheBaseIntact() {
        fixtures(generalFixtures());
        var ctx = context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of());
        var base = engine.generate(ctx);
        assertNotNull(base.plan(),base.issues().toString());
        var policy = new HybridTrainingPolicy();
        var assessment = new RecoveryPolicy.Assessment("test",RecoveryPolicy.State.READY,List.of(),0,Map.of(),null,null,0);
        var preview = new TrainingProgressionService.Preview(assessment,null,base,List.of(),false);
        var rule = registry.require(ctx.protocolId());
        var weeks = policy.weeks(HybridTrainingPolicy.Cycle.UNDULATING,preview,false,false,ctx,rule,base,
                p -> engine.validateManual(ctx,p));
        assertEquals(4,weeks.size());
        assertTrue(weeks.get(1).dynamicReps() < weeks.getFirst().dynamicReps());
        assertEquals(weeks.getFirst().dynamicReps(),weeks.get(2).dynamicReps());
        assertTrue(weeks.get(1).seconds() <= weeks.getFirst().seconds());
        var fixed = policy.weeks(HybridTrainingPolicy.Cycle.UNDULATING,preview,true,false,ctx,rule,base,
                p -> {throw new AssertionError("maintenance");});
        assertEquals(1,fixed.stream().map(w -> w.dynamicReps()).distinct().count());
        var stopped = new TrainingProgressionService.Preview(new RecoveryPolicy.Assessment("test",
                RecoveryPolicy.State.SUSPEND,List.of(),0,Map.of(),null,null,0),null,base,List.of(),false);
        assertEquals(0,policy.weeks(HybridTrainingPolicy.Cycle.RECOVERY,stopped,false,false,ctx,rule,base,null).getFirst().workSets());
    }

    private static Context general(int minutes, int available) {
        return context("nasm_estabilizacao", Goal.GENERAL_FITNESS, Level.LOW, minutes, available, Set.of(), Set.of());
    }

    private static Context context(String protocol, Goal goal, Level experience, int minutes, int available,
                                   Set<Equipment> equipment, Set<Long> observedPower) {
        // Start Monday, Wednesday in the two-day power fixture. More days add alternatives.
        var days = new DayOfWeek[] {DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY,
                DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY};
        var week = Arrays.stream(days).limit(available).map(day -> new Availability(day, minutes)).toList();
        return new Context(protocol, new Readiness(Screening.CLEARED, goal, EnumSet.allOf(Preparation.class),
                Capacity.INDEPENDENT, List.of(new Observation(true, true, true), new Observation(true, true, true))),
                experience, Recovery.NORMAL, equipment, Set.of(), week, Set.of(), Set.of(), Map.of(), observedPower);
    }

    @Test
    void powerNeedsProfessionalAndCurrentRevision() {
        var auth = mock(TrainingExecutionAuthorization.class);
        var actor = mock(org.springframework.security.core.Authentication.class);
        var svc = new PrescriptionGeneration(auth, mock(ClinicalEligibilityService.class), null,null,null,null,null,null,null,null,catalogue,null,null,null);
        var profile = com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder()
                .protocol("nasm_potencia").frequencyPerWeek(1).exerciseHistory("advanced_2_5y")
                .prescriptionIntake(new com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake(
                        Goal.POWER, List.of(new Availability(DayOfWeek.MONDAY,60)), Set.of(),
                        Set.of(Preparation.FAST_FORCE_CONTROL), Recovery.NORMAL, Map.of(1001L,4L))).build();
        var variant = generalFixtures().getFirst();
        fixtures(List.of(variant));
        assertEquals(Set.of(1001L),svc.intake(profile,actor,null).observedPowerVariants());
        verify(auth).requireSpecialist(actor);
        variant.setRevision(5);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->svc.intake(profile,actor,null));
        doThrow(new SecurityException()).when(auth).requireSpecialist(actor);
        assertThrows(SecurityException.class,()->svc.intake(profile,actor,null));
    }

    @Test
    void ignoresNamesForDuplicatePrimeMovers() {
        var rows=generalFixtures();
        var a=new ExerciseEligibilityFilter.Candidate(1,1,"A",rows.get(1).getMetadata());
        assertTrue(WeeklyPrescriptionPlanner.redundant(a,new ExerciseEligibilityFilter.Candidate(2,1,"B",a.metadata())));
        assertFalse(WeeklyPrescriptionPlanner.redundant(a,new ExerciseEligibilityFilter.Candidate(3,1,"C",rows.get(2).getMetadata())));
    }
    @ParameterizedTest
    @ValueSource(strings = {"nasm_estabilizacao","nasm_resistencia_forca","nasm_hipertrofia","nasm_forca_maxima","nasm_potencia"})
    void eligibleSyntheticWeekForEachPhase(String protocol) {
        syntheticWeek(protocol,40);
    }

    @Test
    void commercialCatalog47() {
        syntheticWeek("nasm_hipertrofia",75);
    }

    private void syntheticWeek(String protocol,int minutes) {
        var rule = registry.require(protocol);
        var goal = switch (rule.phase()) {
            case STABILIZATION_ENDURANCE -> Goal.BALANCE;
            case STRENGTH_ENDURANCE -> Goal.STRENGTH;
            case MUSCULAR_DEVELOPMENT -> Goal.HYPERTROPHY;
            case MAXIMAL_STRENGTH -> Goal.STRENGTH;
            case POWER -> Goal.POWER;
        };
        syntheticWeek(protocol,minutes,goal);
    }

    @Test void mobilitySyntheticWeek() {
        syntheticWeek("nasm_estabilizacao",40,Goal.MOBILITY);
    }

    private void syntheticWeek(String protocol,int minutes,Goal goal) {
        var rule = registry.require(protocol);
        var rows = new ArrayList<>(generalFixtures());
        for (var base : generalFixtures()) {
            var data = base.getMetadata();
            rows.add(row(base.getExerciseId()+100, data.patterns().iterator().next(),
                    data.primaryMuscles().iterator().next(), Level.HIGH, Set.of(), Laterality.BILATERAL));
        }
        fixtures(rows);
        var observed = goal == Goal.POWER ? Set.of(1101L,1102L,1103L,1104L,1105L,1106L) : Set.<Long>of();
        var input = context(protocol, goal, Level.HIGH, minutes, 2, Set.of(), observed);
        var six=mainBudget(input,75);
        if (goal == Goal.POWER) {
            var missing = engine.generate(mainBudget(context(protocol,goal,Level.HIGH,minutes,2,Set.of(),Set.of()),75));
            assertNull(missing.plan());
            assertTrue(missing.issues().contains("POWER_OBSERVATION_REQUIRED"),missing.issues().toString());
        }
        var proposal=engine.generate(six);
        assertNotNull(proposal.plan(),protocol+proposal.issues());
        var checked=engine.validateManual(six,SessionDurationCalculator.prepare(six,proposal));
        assertNotNull(checked.plan(),checked.issues().toString());
        var display=checked.plan().sessions().stream().map(s ->
                new com.aneto.registo_horas_service.planos.dto.TrainingDay(s.day().name(),
                s.blocks().stream().flatMap(b -> b.items().stream()).map(i ->
                TrainingExercise.builder().name("Movimento").exerciseId(i.dose().exerciseId()).build()).toList())).toList();
        var guides=GuidedSessionPlanner.build(six,checked,display,rule.label(),engine.currentCandidates(six));
        assertNotNull(guides);
        for(var session:checked.plan().sessions()){
            var guide=guides.get(session.day().name());
            assertEquals(6,guide.phases().size());
            int work=duration.mainSeconds(session,engine.currentCandidates(six));
            assertTrue(work>0 && work<=4500);
            assertEquals(work,guide.phases().stream().filter(x->x.key().equals("WORK")).findFirst().orElseThrow().seconds());
            assertTrue(guide.totalSeconds()>work);
        }
        var result = engine.generate(input);
        assertNotNull(result.plan(), result.status()+result.issues());
        assertEquals(2, result.plan().sessions().size());
        assertTrue(validator.validateGenerated(input,result.plan(),rule,engine.currentCandidates(input)).isEmpty());
        assertEquals(result.plan().sessions().stream().flatMap(day->day.blocks().stream())
                        .flatMap(block->block.items().stream()).map(item->item.dose().exerciseId()).toList(),
                result.selection().stream().map(Selection::exerciseId).toList());
        assertNotNull(engine.validateManual(input,result.plan()).plan());
        // Exercise the real recommendation path too. Only identity and storage are test doubles.
        var auth = mock(TrainingExecutionAuthorization.class);
        var actor = mock(org.springframework.security.core.Authentication.class);
        var owner = new UUID(0, 76);
        when(auth.requireIdentity(actor)).thenReturn(owner.toString());
        var history = mock(TrainingHistoryService.class);
        when(history.recentForPrescription(isNull(), eq(actor), any())).thenReturn(List.of(
                TrainingProgressionServiceTest.observation(owner, 4, 4), TrainingProgressionServiceTest.observation(owner, 9, 4)));
        when(catalogue.findAllById(any())).thenAnswer(call -> {
            var ids = new HashSet<Long>();
            call.<Iterable<Long>>getArgument(0).forEach(ids::add);
            return rows.stream().filter(r -> ids.contains(r.getExerciseId())).toList();
        });
        var progression = new TrainingProgressionService(history, new RecoveryPolicy(), new ProgressionPolicy("fixture", 2, 2),
                new PhaseTransitionService(registry,opt), registry, engine, eligibility, catalogue);
        var service = new PrescriptionGeneration(auth, new ClinicalEligibilityService(), history, progression, engine,
                registry, opt, null, null, null, catalogue, exercises, null, null);
        var screening = new com.aneto.registo_horas_service.planos.dto.ClinicalScreening(true,false,false,
                com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT);
        var profile = com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder()
                .age(36).exerciseHistory("advanced_2_5y").pathology("Nenhuma").clinicalScreening(screening)
                .frequencyPerWeek(2).durationPerSession(minutes+" min").objective(goal.name())
                .prescriptionIntake(new com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake(
                        goal, input.availability(), Set.of(), rule.preparation(), Recovery.NORMAL,
                        observed.stream().collect(java.util.stream.Collectors.toMap(id -> id, id -> 4L)))).build();
        var decision = service.recommend(profile, owner.toString(), actor);
        var option = decision.phases().stream().filter(x -> x.protocol().equals(protocol)).findFirst().orElseThrow();
        assertTrue(option.eligible(), option.toString());
        assertEquals(2, option.sessions());
        assertNotNull(decision.recommended());
        assertEquals(protocol, decision.recommended(), decision.toString());
        profile.setClinicalScreening(new com.aneto.registo_horas_service.planos.dto.ClinicalScreening(true,true,false,
                com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT));
        var blocked = service.recommend(profile,owner.toString(),actor);
        assertNull(blocked.recommended());
        assertTrue(blocked.phases().stream().anyMatch(x -> x.reason().equals("REVIEW_REQUIRED")));

        for(var session : result.plan().sessions()) {
            var work = session.blocks().stream().filter(b -> b.purpose()==Purpose.WORK).toList();
            assertFalse(work.isEmpty());
            for(var block : work) assertEquals(rule.sequence().stream().map(Dose::role).toList(),
                    block.items().stream().map(i->i.dose().role()).toList());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints={40,41,42,43,44,45,46,47,48,49,50})
    void twoDayCore(int minutes) throws Exception {
        var base=context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,45,2,EnumSet.allOf(Equipment.class),Set.of());
        var ctx=new Context(base.protocolId(),new Readiness(Screening.CLEARED,Goal.HYPERTROPHY,EnumSet.allOf(Preparation.class),Capacity.INDEPENDENT,List.of(),true),base.experience(),base.recovery(),base.equipment(),
                Set.of(),List.of(new Availability(DayOfWeek.MONDAY,minutes),new Availability(DayOfWeek.THURSDAY,minutes)),
                Set.copyOf(TrainingQuality.coveragePatterns()),Set.of(),Map.of(),Set.of());
        var rows=new ArrayList<ExerciseCatalogMetadata>();
        for(var spec:new ObjectMapper().readValue(getClass().getResourceAsStream("/catalog-evidence-v1.json"),CommercialReviewController.Evidence[].class)){
            var r=new ExerciseCatalogMetadata(spec.id());
            r.setRevision(spec.revision());
            r.setState(State.VERIFIED);
            r.setMetadata(spec.metadata());
            rows.add(r);
        }
        var items=new TreeMap<Long,Exercises>();
        for(var item:new ObjectMapper().readTree(getClass().getResourceAsStream("/catalog-technical-v1.json"))){
            long id=item.get("id").asLong();
            items.put(id,Exercises.builder().id(id).name(item.get("name").asText()).category(item.get("category").asText())
                    .subcategory(item.get("subcategory").asText(null)).clinicalIndications(item.get("tags").asText(null)).build());
            if(rows.stream().noneMatch(r->r.getExerciseId()==id)) rows.add(new ExerciseCatalogMetadata(id));
        }
        for(var row:rows) items.putIfAbsent(row.getExerciseId(),Exercises.builder().id(row.getExerciseId()).name("verified").build());
        when(exercises.findAll()).thenReturn(List.copyOf(items.values()));
        when(catalogue.findAll()).thenReturn(rows);
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            eligibility.technical=new TechnicalCatalogue(mock(com.aneto.registo_horas_service.planos.repository.ExerciseClassificationProposalRepository.class),
                    exercises,factory.getValidator());
            eligibility.technical.loadEvidence();
            var result=engine.generate(ctx);
            assertNotNull(result.plan(),result.issues().toString());
            var pool=engine.currentCandidates(ctx);
            assertEquals(2, result.plan().sessions().size());
            assertTrue(result.sessionSeconds().values().stream().allMatch(seconds -> seconds <= minutes * 60));
            assertEquals(List.of(),TrainingQuality.assess(result,pool).gaps(),()->minutes+" "+pool.size()+" "+result.sessionSeconds());
        }
    }

    private void fixtures(List<ExerciseCatalogMetadata> rows) {
        when(catalogue.findAllByStateOrderByExerciseId(State.VERIFIED)).thenReturn(rows);
        when(catalogue.findAllById(any())).thenReturn(rows);
        when(exercises.findAllById(any())).thenReturn(rows.stream().map(row -> Exercises.builder()
                .id(row.getExerciseId()).name("SYNTHETIC-" + row.getExerciseId()).build()).toList());
    }

    @Test void liveCatalogRefreshesWithoutRestart() {
        var ctx=general(45,3);
        fixtures(generalFixtures());
        assertFalse(engine.currentCandidates(ctx).containsKey(900001L));
        var dynamic=new ArrayList<>(generalFixtures());
        dynamic.set(0,row(900001, Pattern.SQUAT, Muscle.QUADRICEPS, Level.LOW, Set.of(), Laterality.BILATERAL));
        fixtures(dynamic);
        var plan=engine.generate(ctx);
        assertNotNull(plan.plan());
        assertTrue(plan.selection().stream().anyMatch(x->x.exerciseId()==900001L));
        var inventory=exercises.findAllById(List.of(900001L));
        var item=inventory.stream().filter(e->e.getId()==900001L).findFirst().orElseThrow();
        item.setArchived(true);
        assertFalse(engine.currentCandidates(ctx).containsKey(900001L));
        item.setArchived(false);
        assertTrue(engine.currentCandidates(ctx).containsKey(900001L));
        dynamic.getFirst().setState(State.PENDING_REVIEW);
        assertFalse(engine.currentCandidates(ctx).containsKey(900001L));
    }
    @Test
    void classifyAccessoriesByMuscleInsteadOfDefaultingToLegs() {
        assertEquals('R',WeekComposition.family(row(0,Pattern.ISOLATION,Muscle.BICEPS,Level.LOW,Set.of(),Laterality.BILATERAL).getMetadata()));
        assertEquals('P',WeekComposition.family(row(7,Pattern.ISOLATION,Muscle.TRICEPS,Level.LOW,Set.of(),Laterality.BILATERAL).getMetadata()));
        assertEquals("Full Body",WeekComposition.label(Set.of('P','R','L')));
        assertEquals("Upper",WeekComposition.label(Set.of('P','R')));
        assertEquals("Misto",WeekComposition.label(Set.of('L','R')));
    }
    @Test void coverageSnapshotCannotAdmitUnverifiedRows() {
        assertEquals(31,PrescriptionOrchestrator.COVERAGE_V23.size());
        assertTrue(PrescriptionOrchestrator.COVERAGE_V23.containsAll(Set.of(243L,136L,177L,143L,142L)));
        org.springframework.test.util.ReflectionTestUtils.setField(engine,"hybrid",new HybridTrainingPolicy());
        engine.previousCatalogue("");
        fixtures(generalFixtures());
        var ctx=general(45,3);
        assertTrue(Collections.disjoint(engine.currentCandidates(ctx).keySet(),PrescriptionOrchestrator.COVERAGE_V23));
        assertFalse(engine.generate(ctx).issues().isEmpty());
    }

    @Test void fatLossConcurrentDose() {
        assertEquals(0, HybridTrainingPolicy.resistanceDaysForFatLoss(2));
        assertEquals(2, HybridTrainingPolicy.resistanceDaysForFatLoss(3));
        var slot = new Availability(DayOfWeek.TUESDAY, 20);
        var base = context("nasm_estabilizacao",Goal.GENERAL_FITNESS,Level.LOW,45,3,Set.of(Equipment.BIKE),Set.of());
        var bike = new ExerciseEligibilityFilter.Candidate(200,1,"Synthetic cycling",
                row(200, Pattern.LOCOMOTION,Muscle.QUADRICEPS,Level.LOW,Set.of(Equipment.BIKE),Laterality.BILATERAL).getMetadata());
        var ready = new Context(base.protocolId(),base.readiness(),base.experience(),base.recovery(),base.equipment(),
                Set.of(),List.of(slot),Set.of(),Set.of(),Map.of(200L,true),Set.of());
        var empty = new Plan("test","test",List.of());
        assertEquals("CARDIO_CATALOG_UNAVAILABLE",HybridTrainingPolicy.aerobic(ready,empty,List.of(),RecoveryPolicy.State.READY).issue());
        assertEquals("CARDIO_TOLERANCE_REQUIRED",HybridTrainingPolicy.aerobic(base,empty,List.of(bike),RecoveryPolicy.State.READY).issue());
        assertEquals("CARDIO_RECOVERY_REQUIRED",HybridTrainingPolicy.aerobic(ready,empty,List.of(bike),RecoveryPolicy.State.DELOAD).issue());
        var dose=HybridTrainingPolicy.aerobic(ready,empty,List.of(bike),RecoveryPolicy.State.READY);
        assertNull(dose.issue());
        assertTrue(dose.description().contains("Total 20 min"));
        assertTrue(dose.description().contains("10 min"));
        assertEquals("CARDIO_NO_SLOT",HybridTrainingPolicy.aerobic(ready,new Plan("test","test",
                List.of(new Session(slot.day(),List.of()))),List.of(bike),RecoveryPolicy.State.READY).issue());
    }

    @Test void hybridCoverage() {
        org.springframework.test.util.ReflectionTestUtils.setField(engine,"hybrid",new HybridTrainingPolicy());
        var rows=new ArrayList<ExerciseCatalogMetadata>();
        var patterns=List.of(Pattern.SQUAT,Pattern.HINGE,Pattern.HORIZONTAL_PUSH,Pattern.HORIZONTAL_PULL,Pattern.VERTICAL_PUSH,Pattern.VERTICAL_PULL);
        var muscles=List.of(Muscle.QUADRICEPS,Muscle.HAMSTRINGS,Muscle.PECTORALS,Muscle.RHOMBOIDS,Muscle.DELTOIDS,Muscle.LATISSIMUS_DORSI);
        for(int i=0;i<6;i++) for(var stability:Level.values())
            rows.add(row(5000L+rows.size(),patterns.get(i),muscles.get(i),stability,Set.of(),Laterality.BILATERAL));
        rows.add(verifiedCore());
        var errors=new ArrayList<String>();
        for(var rule:registry.rules()){
            fixtures(rows);
            var ids=new HashSet<Long>();
            rows.forEach(r->ids.add(r.getExerciseId()));
            var ctx=context(rule.id(),rule.goals().iterator().next(),rule.phase()==OptPhase.STABILIZATION_ENDURANCE?Level.LOW:Level.HIGH,90,3,Set.of(),ids);
            var result=engine.generate(ctx);
            if(result.plan()==null || !result.issues().isEmpty()){
                errors.add(rule.id()+result.issues());continue;
            }
            var extended=new ArrayList<>(rows);
            extended.addAll(generalFixtures());
            fixtures(extended);
            assertEquals(result.plan(),engine.generate(ctx,result.plan()).plan());
            engine.previousCatalogue(rows.stream().map(r->r.getExerciseId().toString()).collect(java.util.stream.Collectors.joining(",")));
            assertEquals(result.plan(),engine.generate(ctx).plan());
            engine.previousCatalogue("");
            fixtures(generalFixtures());
            assertNotEquals(result.plan(),engine.generate(ctx,result.plan()).plan());
        }
        assertTrue(errors.isEmpty(),errors.toString());
    }

    TrainingPlanResponse certifiedWeek(UUID client, UUID coach, UUID planId, UUID command,
            com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage storage,
            TrainingAiQuotaService quota) {
        var rows=new ArrayList<ExerciseCatalogMetadata>();
        for(var base:generalFixtures()){
            if(base.getExerciseId()==1006) continue;
            var m=base.getMetadata();
            rows.add(row(base.getExerciseId(),m.patterns().iterator().next(),m.primaryMuscles().iterator().next(),
                Level.LOW,Set.of(Equipment.DUMBBELL),m.laterality()));
        }
        rows.add(row(1007,Pattern.VERTICAL_PUSH,Muscle.DELTOIDS,Level.LOW,Set.of(Equipment.DUMBBELL),Laterality.BILATERAL));
        rows.add(row(1008,Pattern.VERTICAL_PULL,Muscle.LATISSIMUS_DORSI,Level.LOW,Set.of(Equipment.CABLE),Laterality.BILATERAL));
        for(long n:new long[]{1010,1011}){
            var core=new ExerciseCatalogMetadata(n);
            core.setRevision(4);core.setState(State.VERIFIED);
            core.setMetadata(new ExerciseMetadata(Set.of(Muscle.ABDOMINALS),Set.of(Muscle.OBLIQUES),
                Set.of(n==1010?Pattern.ANTI_EXTENSION:Pattern.ANTI_ROTATION),Set.of(Plane.SAGITTAL),
                Set.of(Equipment.MAT),Set.of(),Level.LOW,Level.LOW,Level.LOW,Level.LOW,Laterality.ALTERNATING,
                Set.of(Contraction.ISOMETRIC),Articulation.MULTI_JOINT,EnumSet.allOf(OptPhase.class),
                EnumSet.allOf(Goal.class),EnumSet.allOf(Level.class),Set.of(Capacity.INDEPENDENT),Set.of(),Set.of(ProtocolRegistry.NASM_MODEL)));
            rows.add(core);
        }
        fixtures(rows);
        when(catalogue.findAllById(any())).thenAnswer(call->{
            var ids=new HashSet<Long>();
            call.<Iterable<Long>>getArgument(0).forEach(ids::add);
            return rows.stream().filter(r->ids.contains(r.getExerciseId())).toList();
        });
        // Synthetic movement-specific roles, no default calf attribution.
        for(var r:rows){
            var m=r.getMetadata();
            var synergists=switch(m.patterns().iterator().next()){
                case SQUAT -> Set.of(Muscle.GLUTEALS);
                case LUNGE -> Set.of(Muscle.QUADRICEPS);
                case HINGE -> Set.of(Muscle.GLUTEALS,Muscle.ERECTOR_SPINAE);
                case HORIZONTAL_PUSH -> Set.of(Muscle.DELTOIDS,Muscle.TRICEPS);
                case HORIZONTAL_PULL -> Set.of(Muscle.BICEPS,Muscle.LATISSIMUS_DORSI);
                case VERTICAL_PULL -> Set.of(Muscle.BICEPS);
                default -> m.secondaryMuscles();
            };
            r.setMetadata(new ExerciseMetadata(m.primaryMuscles(),synergists,m.patterns(),m.planes(),m.equipment(),
                m.alternativeEquipment(),m.difficulty(),m.stabilityDemand(),m.motorControlDemand(),m.impact(),
                m.laterality(),m.contractions(),m.articulation(),m.optPhases(),m.goals(),m.experience(),
                m.functionalCapacity(),m.restrictions(),Set.of(ProtocolRegistry.NASM_MODEL)));
        }
        var labels=Map.of(1001L,"Agachamento",1002L,"Press de peito no solo",1003L,"Remada",1004L,"Dobradiça da anca unilateral",
            1005L,"Afundo",1007L,"Press vertical com halteres",1008L,"Puxada vertical",1010L,"Anti-extensão alternada",1011L,"Anti-rotação alternada");
        when(exercises.findAllById(any())).thenAnswer(call->{
            var ids=new HashSet<Long>();
            call.<Iterable<Long>>getArgument(0).forEach(ids::add);
            return rows.stream().filter(r->ids.contains(r.getExerciseId())).map(r->Exercises.builder()
                .id(r.getExerciseId()).name(labels.get(r.getExerciseId())).build()).toList();
        });
        rows.forEach(r->when(catalogue.findById(r.getExerciseId())).thenReturn(Optional.of(r)));
        var actor=mock(org.springframework.security.core.Authentication.class);
        var auth=mock(TrainingExecutionAuthorization.class);
        var current=com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO.builder()
            .id(planId.toString()).clienteId(client).contaAssociada(true).nomeAluno(client.toString())
            .especialista(coach.toString()).link("plan").estadoPedido("PENDENTE").build();
        when(actor.getName()).thenReturn(coach.toString());
        when(auth.requireIdentity(actor)).thenReturn(coach.toString());
        when(auth.hasRole(actor,"ESPECIALISTA")).thenReturn(true);
        when(auth.loadPlan(planId,true)).thenReturn(current);
        when(auth.isAssignedSpecialist(current,actor)).thenReturn(true);
        var history=mock(TrainingHistoryService.class);
        when(history.recentForPrescription(eq(current),eq(actor),any())).thenReturn(List.of(
            TrainingProgressionServiceTest.observation(client,4,4),TrainingProgressionServiceTest.observation(client,9,4)));
        var progression=new TrainingProgressionService(history,new RecoveryPolicy(),new ProgressionPolicy("fixture",2,2),
            new PhaseTransitionService(registry,opt),registry,engine,eligibility,catalogue);
        var service=new PrescriptionGeneration(auth,new ClinicalEligibilityService(),history,progression,engine,registry,opt,
            mock(PlanoService.class),mock(com.aneto.registo_horas_service.planos.service.Impl.PlanoRegistoHelper.class),
            storage,catalogue,exercises,mock(jakarta.persistence.EntityManager.class),null);
        var env=new org.springframework.mock.env.MockEnvironment();
        env.setActiveProfiles("test","cert47");
        var json=new ObjectMapper().findAndRegisterModules();
        var sim=new CommercialSimulation(quota,json);
        var gate=new AiPersonalizationGateway(null,json,env,quota,true,"gemini-3.8-flash",3000,1200,3,36000,
            new java.math.BigDecimal("0.75"),new java.math.BigDecimal("3.75"));
        org.springframework.test.util.ReflectionTestUtils.setField(gate,"simulation",sim);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"simulation",sim);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"v1Only",true);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"personalization",
            new ControlledAiPersonalizationService(engine,new ExerciseRanker(policy),gate));
        String protocol="nasm_hipertrofia";
        var profile=com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder().age(36)
            .heightCm(175d).weightKg(70d).protocol(protocol).exerciseHistory("advanced_2_5y").pathology("Nenhuma")
            .clinicalScreening(new com.aneto.registo_horas_service.planos.dto.ClinicalScreening(true,false,false,
                com.aneto.registo_horas_service.planos.dto.ClinicalScreening.FunctionalCapacity.INDEPENDENT))
            .frequencyPerWeek(2).durationPerSession("75 min").objective("HYPERTROPHY")
            .prescriptionIntake(new com.aneto.registo_horas_service.planos.dto.request.PrescriptionIntake(Goal.HYPERTROPHY,
                List.of(new Availability(DayOfWeek.MONDAY,75),new Availability(DayOfWeek.THURSDAY,75)),
                Set.of(Equipment.MAT,Equipment.DUMBBELL,Equipment.CABLE),registry.require(protocol).preparation(),Recovery.NORMAL,Map.of())).build();
        try {
            var generated=sim.commercial(command,()->service.generate(profile,client.toString(),"plan",planId.toString(),actor,false));
            assertNull(generated.getClinicalReview());
            assertNotNull(generated.getProgressionSnapshot());
            var result=generated.getDeterministicPrescription();
            assertEquals(2,result.plan().sessions().size());
            assertFalse(result.muscleVolume().containsKey(Muscle.CALVES));
            assertNotNull(result.muscleVolume().get(Muscle.PECTORALS));
            assertTrue(result.sessionSeconds().values().stream().allMatch(v->v>0 && v<=75*60*93/100));
            return generated;
        } finally { gate.shutdown(); }
    }

    @Test void operationalMarginRange(){
        var service=new PrescriptionGeneration(null,null,null,null,null,null,null,null,null,null,null,null,null,null);
        service.setMarginPercent(5);
        service.setMarginPercent(10);
        assertThrows(IllegalArgumentException.class,()->service.setMarginPercent(4));
        assertThrows(IllegalArgumentException.class,()->service.setMarginPercent(11));
    }

    @Test void exerciseEffortAndHistory(){
        var ctx=context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,75,2,Set.of(Equipment.DUMBBELL),Set.of());
        var rule=registry.require(ctx.protocolId());
        var limits=policy.limits(ctx,rule);
        var c=new ExerciseEligibilityFilter.Candidate(1004,4,"Unilateral",generalFixtures().get(3).getMetadata());
        var first=TrainingQuality.dose(ctx,rule,c,limits);
        assertTrue(TrainingQuality.extraReserve(ctx,c));
        assertEquals(0,first.increase());
        var tolerated=new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),ctx.equipment(),
            Set.of(),ctx.availability(),Set.of(),Set.of(),Map.of(1004L,true),Set.of(),2,Set.of());
        var effort=new Context(ctx.protocolId(),ctx.readiness(),ctx.experience(),ctx.recovery(),ctx.equipment(),
            Set.of(),ctx.availability(),Set.of(),Set.of(),Map.of(1004L,true),Set.of(),2,Set.of(1004L));
        var target=TrainingQuality.dose(tolerated,rule,c,limits);
        assertTrue(target.repetitions()>first.repetitions());
        assertTrue(target.rest()<first.rest());
        assertEquals(0,TrainingQuality.dose(effort,rule,c,limits).increase());
        assertTrue(TrainingQuality.extraReserve(effort,c));
    }

    @Test void completeV1Week() {
        var db=mock(com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage.class);
        var quota=mock(TrainingAiQuotaService.class);
        var plan=certifiedWeek(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),db,quota);
        verify(db).save("plan",plan);
        verify(quota).reserveFinancial(any(),anyInt(),eq(1200));
    }

    @Test
    void weeklyPersonalizationUsesCatalogAndRejectsChangedFocus() {
        var rows = new ArrayList<>(generalFixtures());
        rows.add(row(1007, Pattern.ISOLATION, Muscle.BICEPS, Level.LOW, Set.of(), Laterality.BILATERAL));
        rows.add(row(1008, Pattern.ISOLATION, Muscle.TRICEPS, Level.LOW, Set.of(), Laterality.BILATERAL));
        rows.add(row(1009, Pattern.VERTICAL_PUSH, Muscle.DELTOIDS, Level.LOW, Set.of(), Laterality.BILATERAL));
        rows.add(row(1010, Pattern.VERTICAL_PULL, Muscle.LATISSIMUS_DORSI, Level.LOW, Set.of(), Laterality.BILATERAL));
        var core=new ExerciseCatalogMetadata(6000L);
        core.setRevision(4);
        core.setState(State.VERIFIED);
        core.setMetadata(new ExerciseMetadata(Set.of(Muscle.ABDOMINALS),Set.of(Muscle.OBLIQUES),Set.of(Pattern.ANTI_EXTENSION),Set.of(Plane.SAGITTAL),
                Set.of(),Set.of(),Level.LOW,Level.LOW,Level.LOW,Level.LOW,Laterality.ALTERNATING,
                Set.of(Contraction.ISOMETRIC),Articulation.MULTI_JOINT,EnumSet.allOf(OptPhase.class),EnumSet.allOf(Goal.class),EnumSet.allOf(Level.class),
                Set.of(Capacity.INDEPENDENT),Set.of(),Set.of(ProtocolRegistry.NASM_MODEL)));
        rows.add(core);
        fixtures(rows);
        var limits = new PrescriptionPolicy("weekly-policy", "25,20,20,15,10,5,5", 8, 12, 10, "3,7,2", "85,95,80");
        var checks = new PrescriptionValidator(opt, limits, duration, volume);
        var service = new PrescriptionOrchestrator(registry, opt, eligibility,
                new WeeklyPrescriptionPlanner(new ExerciseRanker(limits), duration, volume, checks, limits), checks, duration, volume);
        for (var groups : weeklyExamples()) {
            var ctx = focusedWeek(groups);
            var result = service.generate(ctx);
            assertNotNull(result.plan(), groups + " " + result.issues());
            assertEquals(groups.size(), result.plan().sessions().size());
            assertTrue(service.validateManual(ctx,result.plan()).issues().isEmpty());
            var pool = service.currentCandidates(ctx);
            assertTrue(TrainingQuality.assessPlan(result.plan(),pool).gaps().isEmpty());
            for (int i=0; i<groups.size(); i++) {
                var muscles = EnumSet.noneOf(Muscle.class);
                for (var block : result.plan().sessions().get(i).blocks())
                    for (var item : block.items()) muscles.addAll(pool.get(item.dose().exerciseId()).metadata().primaryMuscles());
                for (var group:groups.get(i))
                    assertTrue(com.aneto.registo_horas_service.planos.modelos.WeeklyRules.matches(group,muscles));
            }
            var changed = new ArrayList<>(groups);
            changed.set(0,List.of("GEMEOS"));
            assertNull(service.validateManual(focusedWeek(changed), result.plan()).plan());
            assertNull(service.generate(focusedWeek(changed)).plan());
        }
        assertNull(service.generate(focusedWeek(Collections.nCopies(5,List.of("GLUTEOS")))).plan());
    }

    private static List<List<List<String>>> weeklyExamples() {
        var a = List.of(List.of("GLUTEOS","PERNAS"),List.of("CORE"),List.of("GLUTEOS"),
                List.of("ABDOMINAIS"),List.of("GLUTEOS"));
        var b = List.of(List.of("PEITO","BICEPS"),List.of("COSTAS","TRICEPS"),
                List.of("PERNAS"),List.of("OMBROS","CORE"));
        return List.of(a,b);
    }

    private static Context mainBudget(Context c, int minutes) {
        return new Context(c.protocolId(), c.readiness(), c.experience(), c.recovery(), c.equipment(),
                c.declaredConditions(), c.availability().stream().map(a -> new Availability(a.day(), minutes)).toList(),
                c.requiredPatterns(), c.preferredIds(), c.latestTolerated(), c.observedPowerVariants(),
                c.preferredFrequency(), c.highEffortIds(), c.weeklyGroups(), true);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints={20,45,60,67,75,90})
    void separateMainDuration(int minutes) throws Exception {
        fixtures(generalFixtures());
        var base=context("nasm_estabilizacao", Goal.GENERAL_FITNESS, Level.MODERATE, minutes,2,Set.of(),Set.of());
        var c=mainBudget(base,minutes);
        var generated=engine.generate(c);
        assertNotNull(generated.plan(),generated.issues().toString());
        var result=engine.validateManual(c,SessionDurationCalculator.prepare(c,generated));
        assertNotNull(result.plan(),result.issues().toString());
        var days=result.plan().sessions().stream().map(s ->
            new com.aneto.registo_horas_service.planos.dto.TrainingDay(s.day().name(),
                s.blocks().stream().flatMap(b -> b.items().stream()).map(i ->
                    TrainingExercise.builder().name("Movimento").exerciseId(i.dose().exerciseId()).build()).toList())).toList();
        var guides=GuidedSessionPlanner.build(c,result,days,"NASM",engine.currentCandidates(c));
        assertNotNull(guides);
        for(var session:result.plan().sessions()){
            var g=guides.get(session.day().name());
            assertEquals(List.of("WARM_UP","MOBILITY","PREP","WORK","CORE","COOL_DOWN"),g.phases().stream().map(x->x.key()).toList());
            assertTrue(g.phases().stream().allMatch(x->x.seconds()>0 && !x.instruction().isBlank()));
            int work=g.phases().get(3).seconds();
            assertTrue(work<=minutes*60);
            assertEquals(new SessionDurationCalculator().mainSeconds(session,engine.currentCandidates(c)),work);
            assertEquals(g.totalSeconds(),g.phases().stream().mapToInt(x->x.seconds()).sum());
            assertTrue(g.totalSeconds()>work);
            assertEquals(g,new ObjectMapper().readValue(new ObjectMapper().writeValueAsBytes(g),g.getClass()));
        }
    }

    private static ExerciseCatalogMetadata verifiedCore(){
        var core=new ExerciseCatalogMetadata(6000L);
        core.setRevision(4);
        core.setState(State.VERIFIED);
        core.setMetadata(new ExerciseMetadata(Set.of(Muscle.ABDOMINALS),Set.of(Muscle.OBLIQUES),Set.of(Pattern.ANTI_EXTENSION),Set.of(Plane.SAGITTAL),
                Set.of(),Set.of(),Level.LOW,Level.LOW,Level.LOW,Level.LOW,Laterality.ALTERNATING,
                Set.of(Contraction.ISOMETRIC),Articulation.MULTI_JOINT,EnumSet.allOf(OptPhase.class),EnumSet.allOf(Goal.class),EnumSet.allOf(Level.class),
                Set.of(Capacity.INDEPENDENT),Set.of(),Set.of(ProtocolRegistry.NASM_MODEL)));
        return core;
    }

    @Test void boundedRestAllocation(){
        // Greedy allocation takes four seconds, but two three-second groups fill the gap exactly.
        assertArrayEquals(new int[]{0,2},WeeklyPrescriptionPlanner.restAllocation(6,new int[]{4,3},new int[]{1,2}));
        assertArrayEquals(new int[]{1,0},WeeklyPrescriptionPlanner.restAllocation(5,new int[]{4,3},new int[]{1,2}));
        assertArrayEquals(new int[]{1,2,0},WeeklyPrescriptionPlanner.restAllocation(30,new int[]{4,3,0},new int[]{1,2,5}));
        assertArrayEquals(new int[]{0},WeeklyPrescriptionPlanner.restAllocation(0,new int[]{3},new int[]{5}));
        for(int gap=0;gap<=60;gap++){
            int[] inc=WeeklyPrescriptionPlanner.restAllocation(gap,new int[]{3,4,5},new int[]{2,3,4});
            int expected=0;
            for(int a=0;a<=2;a++)for(int b=0;b<=3;b++)for(int c=0;c<=4;c++){
                int sum=3*a+4*b+5*c;
                if(sum<=gap)expected=Math.max(expected,sum);
            }
            assertTrue(inc[0]<=2 && inc[1]<=3 && inc[2]<=4);
            assertEquals(expected,3*inc[0]+4*inc[1]+5*inc[2]);
        }
        assertEquals("6:15:00",PrescriptionGeneration.weeklyTime(22500));
        assertEquals("4:02:22",PrescriptionGeneration.weeklyTime(22500-7958));
    }

    @Test void completeMainBudget() {
        var rows=new ArrayList<>(generalFixtures());
        rows.set(0,row(1001,Pattern.SQUAT,Muscle.QUADRICEPS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.set(1,row(1002,Pattern.HORIZONTAL_PUSH,Muscle.PECTORALS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.set(2,row(1003,Pattern.HORIZONTAL_PULL,Muscle.RHOMBOIDS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1011,Pattern.CARRY,Muscle.FOREARMS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1012,Pattern.ISOLATION,Muscle.ROTATOR_CUFF,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1007,Pattern.VERTICAL_PUSH,Muscle.DELTOIDS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1008,Pattern.VERTICAL_PULL,Muscle.LATISSIMUS_DORSI,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1009,Pattern.ISOLATION,Muscle.BICEPS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(row(1010,Pattern.ISOLATION,Muscle.TRICEPS,Level.LOW,Set.of(),Laterality.UNILATERAL));
        rows.add(verifiedCore());
        fixtures(rows);
        var base=context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,75,2,EnumSet.allOf(Equipment.class),Set.of());
        var tolerated=rows.stream().collect(java.util.stream.Collectors.toMap(ExerciseCatalogMetadata::getExerciseId,r->true));
        var c=new Context(base.protocolId(),base.readiness(),base.experience(),base.recovery(),base.equipment(),
                base.declaredConditions(),base.availability(),Set.copyOf(TrainingQuality.coveragePatterns()),Set.of(),tolerated,Set.of(),2,Set.of(),null,true);
        var result=engine.generate(c);
        assertNotNull(result.plan(),result.issues().toString());
        assertTrue(TrainingQuality.assessPlan(result.plan(),engine.currentCandidates(c)).gaps().isEmpty());
        var times=result.plan().sessions().stream().map(s->new SessionDurationCalculator().mainSeconds(s,engine.currentCandidates(c))).toList();
        var trimmed=new Plan(result.plan().protocolVersion(),result.plan().policyVersion(),
                result.plan().sessions().stream().map(s->new Session(s.day(),s.blocks().stream()
                        .filter(b->b.items().getFirst().dose().exerciseId()<1009 || b.purpose()==Purpose.CORE)
                        .toList(),s.preparation())).toList());
        assertNotNull(engine.validateManual(c,trimmed).plan());
        String snapshot=trimmed.toString();
        String note=engine.complementReview(c,trimmed);
        assertTrue(note.contains("Proposta para revisão profissional") && note.contains("acréscimo estimado"),note);
        assertEquals(snapshot,trimmed.toString());
        var reduced=new Context(c.protocolId(),c.readiness(),c.experience(),Recovery.REDUCED,c.equipment(),
                c.declaredConditions(),c.availability(),c.requiredPatterns(),Set.of(),tolerated,Set.of(),2,Set.of(),null,true);
        assertEquals("",engine.complementReview(reduced,trimmed));
        assertEquals("",engine.complementReview(base,trimmed));
        assertTrue(times.contains(4500),()->times.toString()+result.plan().sessions().stream().map(s->s.blocks().stream().map(b->b.items().getFirst().dose().exerciseId()+"x"+b.items().getFirst().dose().sets()).toList()).toList());
    }

    private static void measureWeekly(PrescriptionOrchestrator engine) throws Exception {
        // Evaluate optional complements independently of the approved time totals.
        var lines=new ArrayList<String>();
        for(int n:List.of(1,2,3)) {
            var c=mainBudget(context("nasm_hipertrofia",Goal.HYPERTROPHY,Level.HIGH,75,n,EnumSet.allOf(Equipment.class),Set.of()),75);
            var r=engine.generate(c);
            if(r.plan()!=null)for(var day:r.plan().sessions())
                lines.add("auto "+n+" "+day.day()+" "+new SessionDurationCalculator().mainSeconds(day,engine.currentCandidates(c)));
        }
        for(var groups:weeklyExamples())for(int m:List.of(60,75)){
            var c=mainBudget(focusedWeek(groups,EnumSet.allOf(Equipment.class)),m);
            var result=engine.generate(c);
            assertNotNull(result.plan(),result.issues().toString());
            var pool=engine.currentCandidates(c);
            assertTrue(WeeklyFocus.issues(c,result.plan(),pool).isEmpty());
            if(groups.size()==5 && m==75){
                lines.add("review "+engine.complementReview(c,result.plan()));
                var ceiling=engine.weeklyCeiling(c).orElseThrow();
                assertTrue(ceiling<5*4500,"Expected unreachable target: "+ceiling);
                var days=result.plan().sessions().stream().map(s ->
                    new com.aneto.registo_horas_service.planos.dto.TrainingDay(s.day().name(),
                    s.blocks().stream().flatMap(b -> b.items().stream()).map(i ->
                    TrainingExercise.builder().name("Movimento").exerciseId(i.dose().exerciseId()).build()).toList())).toList();
                var guides=GuidedSessionPlanner.build(c,result,days,"NASM",pool);
                assertNotNull(guides);
                var report=new ArrayList<Map<String,Object>>();
                for(var day:result.plan().sessions()){
                    var guide=guides.get(day.day().name());
                    var phases=new TreeMap<String,Integer>();
                    guide.phases().forEach(x->phases.put(x.key(),x.seconds()));
                    assertEquals(6,phases.size());
                    assertEquals(new SessionDurationCalculator().mainSeconds(day,pool),phases.get("WORK"));
                    report.add(Map.of("day",day.day().name(),"requested",4500,"total",guide.totalSeconds(),"phases",phases));
                }
                int weekly=result.plan().sessions().stream().mapToInt(s->new SessionDurationCalculator().mainSeconds(s,pool)).sum();
                assertTrue(weekly<=ceiling);
                var service=new PrescriptionGeneration(null,null,null,null,engine,null,null,null,null,null,null,null,null,null);
                var response=TrainingPlanResponse.builder().plan(days).summary("DEV").build();
                response.setSessionGuides(guides);
                service.summarizeDuration(response,c,result,false);
                assertTrue(response.getSummary().contains("Principal "+PrescriptionGeneration.weeklyTime(weekly)+" de 6:15:00"));
                int all=guides.values().stream().mapToInt(g->g.totalSeconds()).sum();
                assertTrue(response.getSummary().contains("Total das seis fases "+PrescriptionGeneration.weeklyTime(all)));
                assertTrue(response.getSummary().contains("Faltam "+PrescriptionGeneration.weeklyTime(22500-weekly)));
                assertTrue(response.getSummary().contains("Meta semanal inviável"));
                assertFalse(response.getSummary().contains("Proposta para revisão"));
                assertTrue(weekly>=7958,"Regressão na distribuição semanal de referência");
                assertTrue(result.plan().sessions().stream().allMatch(s->new SessionDurationCalculator().mainSeconds(s,pool)>=1314));
                assertTrue(TrainingQuality.assessPlan(result.plan(),pool).gaps().isEmpty());
                var reviewed=engine.validateManual(c,SessionDurationCalculator.prepare(c,result));
                assertNotNull(reviewed.plan(),reviewed.issues().toString());
                assertEquals(weekly,reviewed.plan().sessions().stream()
                        .mapToInt(s->new SessionDurationCalculator().mainSeconds(s,pool)).sum());
                result.muscleVolume().forEach((muscle,volume)->{
                    var work=volume.byPurpose().getOrDefault(Purpose.WORK,new Counts(0,0));
                    var core=volume.byPurpose().getOrDefault(Purpose.CORE,new Counts(0,0));
                    int direct=work.direct()+core.direct();
                    assertTrue(direct<=12 && direct+work.indirect()+core.indirect()<=16);
                    if(Boolean.getBoolean("training.comparison") && (direct==12 || direct+work.indirect()+core.indirect()==16))
                        lines.add("limit "+muscle+" direct="+direct+" indirect="+(work.indirect()+core.indirect()));
                });
                new ObjectMapper().writeValue(java.nio.file.Path.of(Boolean.getBoolean("training.comparison") ? "target/comparison-validation.json" : "target/training-validation.json").toFile(),
                        Map.of("ceiling",ceiling,"days",report));
            }
            for(var day:result.plan().sessions()){
                int work=new SessionDurationCalculator().mainSeconds(day,pool);
                assertTrue(work>0 && work<=m*60);
                if(Boolean.getBoolean("training.comparison") && m==75 && groups.size()==5)
                    lines.add("selection "+day.day()+" "+day.blocks().stream().map(block->{
                        var dose=block.items().getFirst().dose();
                        return dose.exerciseId()+"x"+dose.sets()+"r"+dose.reps();
                    }).toList());
                lines.add(groups.size()+" days "+m+" "+day.day()+" main="+work+" total="+result.sessionSeconds().get(day.day()));
            }
        }
        java.nio.file.Files.write(java.nio.file.Path.of(Boolean.getBoolean("training.comparison") ? "target/comparison-duration.txt" : "target/six-duration.txt"),lines);
    }

    private static void verifyWeeklyCatalog(PrescriptionOrchestrator engine, String reportName) throws Exception {
        var report = new ArrayList<String>();
        for (var groups : weeklyExamples()) {
            var ctx = focusedWeek(groups, EnumSet.allOf(Equipment.class));
            var pool = engine.currentCandidates(ctx);
            var missing = groups.stream().flatMap(List::stream).distinct()
                    .filter(g -> pool.values().stream().noneMatch(c -> WeeklyFocus.priority(List.of(g), c) > 0)).toList();
            var result = engine.generate(ctx);
            if (missing.isEmpty()) {
                assertNotNull(result.plan(), groups + " " + result.issues());
                assertTrue(WeeklyFocus.issues(ctx, result.plan(), pool).isEmpty());
                assertTrue(engine.validateManual(ctx, result.plan()).issues().isEmpty());
            } else {
                assertNull(result.plan());
                assertFalse(result.issues().isEmpty());
            }
            report.add(groups.size() + " days | candidates=" + pool.size() + " | unavailable=" + missing
                    + " | " + result.status() + " | " + result.issues());
        }
        java.nio.file.Files.write(java.nio.file.Path.of("target", reportName + ".txt"), report);
    }

    private static Context focusedWeek(List<List<String>> groups) {
        return focusedWeek(groups, Set.of(Equipment.DUMBBELL));
    }

    private static Context focusedWeek(List<List<String>> groups, Set<Equipment> equipment) {
        var c = context("nasm_hipertrofia", Goal.HYPERTROPHY, Level.HIGH, 60, groups.size(), equipment, Set.of());
        return new Context(c.protocolId(), c.readiness(), c.experience(), c.recovery(), c.equipment(),
                c.declaredConditions(), c.availability(), Set.copyOf(TrainingQuality.coveragePatterns()), c.preferredIds(),
                c.latestTolerated(), c.observedPowerVariants(), groups.size(), Set.of(), groups);
    }
    private static List<ExerciseCatalogMetadata> generalFixtures() {
        return List.of(
                row(1001, Pattern.SQUAT, Muscle.QUADRICEPS, Level.LOW, Set.of(), Laterality.BILATERAL),
                row(1002, Pattern.HORIZONTAL_PUSH, Muscle.PECTORALS, Level.LOW, Set.of(), Laterality.BILATERAL),
                row(1003, Pattern.HORIZONTAL_PULL, Muscle.RHOMBOIDS, Level.LOW, Set.of(), Laterality.BILATERAL),
                row(1004, Pattern.HINGE, Muscle.HAMSTRINGS, Level.LOW, Set.of(), Laterality.UNILATERAL),
                row(1005, Pattern.LUNGE, Muscle.GLUTEALS, Level.LOW, Set.of(), Laterality.UNILATERAL),
                row(1006, Pattern.ANTI_EXTENSION, Muscle.ABDOMINALS, Level.LOW, Set.of(), Laterality.BILATERAL));
    }

    private static ExerciseCatalogMetadata row(long id, Pattern pattern, Muscle muscle, Level stability,
                                               Set<Equipment> equipment, Laterality laterality) {
        return row(id, pattern, muscle, stability, equipment, laterality, Set.of(), Set.of(Capacity.INDEPENDENT));
    }

    private static ExerciseCatalogMetadata row(long id, Pattern pattern, Muscle muscle, Level stability,
                                               Set<Equipment> equipment, Laterality laterality,
                                               Set<Restriction> restrictions, Set<Capacity> capacities) {
        var row = new ExerciseCatalogMetadata(id);
        row.setRevision(4);
        row.setState(State.VERIFIED);
        var secondary = switch (pattern) {
            case ISOLATION -> laterality==Laterality.BILATERAL ? Muscle.CALVES : muscle==Muscle.ROTATOR_CUFF ? Muscle.DELTOIDS : Muscle.FOREARMS;
            case CARRY -> Muscle.TRAPEZIUS;
            case VERTICAL_PUSH -> Muscle.TRICEPS;
            case VERTICAL_PULL -> Muscle.TRAPEZIUS;
            case HORIZONTAL_PUSH -> Muscle.TRICEPS;
            case HORIZONTAL_PULL -> Muscle.BICEPS;
            case HINGE -> Muscle.ERECTOR_SPINAE;
            case ANTI_EXTENSION -> Muscle.OBLIQUES;
            default -> Muscle.CALVES;
        };
        row.setMetadata(new ExerciseMetadata(Set.of(muscle), Set.of(secondary), Set.of(pattern), Set.of(Plane.SAGITTAL),
                equipment, Set.of(), Level.LOW, stability, Level.LOW, Level.LOW, laterality,
                Set.of(Contraction.CONCENTRIC, Contraction.ECCENTRIC), Articulation.MULTI_JOINT,
                EnumSet.allOf(OptPhase.class), EnumSet.allOf(Goal.class), EnumSet.allOf(Level.class),
                capacities, restrictions, Set.of(ProtocolRegistry.NASM_MODEL)));
        return row;
    }
    // Offline comparison only. Keep proposals out of the verified snapshot and the Coordinator report.
    private static void compareProposals(PrescriptionOrchestrator engine,ExerciseEligibilityFilter eligibility,
            List<ExerciseCatalogMetadata> rows,List<Exercises> entities,ExerciseRepository exercises,ObjectMapper mapper) throws Exception {
        var ctx=mainBudget(focusedWeek(weeklyExamples().getFirst(),EnumSet.allOf(Equipment.class)),75);
        var original=engine.currentCandidates(ctx);
        var old=eligibility.technical;
        int count=rows.size();
        var report=new ArrayList<String>();
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory();
            var stream=IntelligentPrescriptionTest.class.getResourceAsStream("/catalog-technical-v1.json")){
            var proposals=mock(com.aneto.registo_horas_service.planos.repository.ExerciseClassificationProposalRepository.class);
            var technical=new TechnicalCatalogue(proposals,exercises,factory.getValidator());
            technical.loadEvidence();
            eligibility.technical=technical;
            for(var x:mapper.readTree(stream)){
                long id=x.required("id").asLong();
                if(rows.stream().anyMatch(r->r.getExerciseId()==id))continue;
                var row=new ExerciseCatalogMetadata(id);
                row.setState(State.PENDING_REVIEW);
                row.setRevision(1);
                rows.add(row);
                entities.add(Exercises.builder().id(id).name(x.required("name").asText())
                    .category(x.path("category").asText(null)).subcategory(x.path("subcategory").asText(null))
                    .clinicalIndications(x.path("tags").asText(null)).build());
            }
            var pool=engine.currentCandidates(ctx);
            var extra=pool.values().stream().filter(c->!original.containsKey(c.id())).toList();
            assertFalse(extra.isEmpty());
            assertTrue(extra.stream().allMatch(c->TechnicalCatalogue.inferred(c.revision())));
            assertTrue(pool.keySet().containsAll(original.keySet()));
            report.add("verified="+original.size()+" technical="+extra.size());
            var result=engine.generate(ctx);
            assertNotNull(result.plan(),result.issues().toString());
            assertTrue(WeeklyFocus.issues(ctx,result.plan(),pool).isEmpty());
            assertTrue(TrainingQuality.assessPlan(result.plan(),pool).gaps().isEmpty());
            var calc=new SessionDurationCalculator();
            int sum=0;
            for(var day:result.plan().sessions()){
                int main=calc.mainSeconds(day,pool);
                assertTrue(main>0 && main<=4500);
                sum+=main;
                report.add(day.day()+" "+main+" proposals="+day.blocks().stream().flatMap(b->b.items().stream())
                    .map(i->i.dose().exerciseId()).filter(id->!original.containsKey(id)).toList());
            }
            report.add("seconds="+sum+" ceiling="+engine.weeklyCeiling(ctx).orElse(-1));
            // Measure each option independently: combinations can hide losses on individual days.
            var pending=List.copyOf(rows.subList(count,rows.size()));
            var inventory=List.copyOf(entities.subList(count,entities.size()));
            var selected=new ArrayList<Integer>();
            for(int i=0;i<pending.size();i++){
                long id=pending.get(i).getExerciseId();
                if(!pool.containsKey(id))continue;
                rows.subList(count,rows.size()).clear();
                entities.subList(count,entities.size()).clear();
                rows.add(pending.get(i));
                entities.add(inventory.get(i));
                var trialPool=engine.currentCandidates(ctx);
                assertEquals(original.size()+1,trialPool.size());
                var trial=engine.generate(ctx);
                if(trial.plan()==null || !WeeklyFocus.issues(ctx,trial.plan(),trialPool).isEmpty()
                    || !TrainingQuality.assessPlan(trial.plan(),trialPool).gaps().isEmpty())continue;
                var times=trial.plan().sessions().stream().mapToInt(s->calc.mainSeconds(s,trialPool)).toArray();
                assertEquals(5,times.length);
                assertTrue(Arrays.stream(times).allMatch(seconds->seconds>0 && seconds<=4500));
                var uses=trial.plan().sessions().stream().flatMap(s->s.blocks().stream()).flatMap(b->b.items().stream())
                    .filter(item->item.dose().exerciseId()==id).count();
                if(uses>0)selected.add(i);
                if(uses>0)report.add("single "+id+" "+Arrays.stream(times).sum()+" "+Arrays.toString(times));
            }
            // Restrict pair comparisons to options actually selected, with a bounded offline workload.
            var shortlist=selected.stream().limit(8).toList();
            for(int i:shortlist)for(int j:shortlist){
                if(i>=j)continue;
                rows.subList(count,rows.size()).clear();
                entities.subList(count,entities.size()).clear();
                rows.addAll(List.of(pending.get(i),pending.get(j)));
                entities.addAll(List.of(inventory.get(i),inventory.get(j)));
                var trialPool=engine.currentCandidates(ctx);
                var trial=engine.generate(ctx);
                if(trial.plan()==null || !WeeklyFocus.issues(ctx,trial.plan(),trialPool).isEmpty()
                    || !TrainingQuality.assessPlan(trial.plan(),trialPool).gaps().isEmpty())continue;
                var times=trial.plan().sessions().stream().mapToInt(s->calc.mainSeconds(s,trialPool)).toArray();
                var used=trial.plan().sessions().stream().flatMap(s->s.blocks().stream()).flatMap(b->b.items().stream())
                    .map(item->item.dose().exerciseId()).filter(id->!original.containsKey(id)).distinct().sorted().toList();
                if(used.size()==2 && Arrays.stream(times).min().orElseThrow()>=1270 && Arrays.stream(times).sum()>7394)
                    report.add("pair "+used+" "+Arrays.stream(times).sum()+" "+Arrays.toString(times));
            }
            java.nio.file.Files.write(java.nio.file.Path.of("target/proposal-review.txt"),report);
        }finally{
            rows.subList(count,rows.size()).clear();
            entities.subList(count,entities.size()).clear();
            eligibility.technical=old;
        }
        assertEquals(original.keySet(),engine.currentCandidates(ctx).keySet());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="fitness.snapshot",matches=".+")
    void fitnessCoexistence() throws Exception {
        var mapper = new ObjectMapper();
        var rows = new ArrayList<ExerciseCatalogMetadata>();
        var entities = new ArrayList<Exercises>();
        for(var x: mapper.readTree(java.nio.file.Path.of(System.getProperty("fitness.snapshot")).toFile())){
            assertEquals("VERIFIED",x.path("state").asText());
            var row=new ExerciseCatalogMetadata();
            row.setExerciseId(x.path("id").asLong());
            row.setRevision(x.path("revision").asLong());
            row.setState(State.valueOf(x.path("state").asText()));
            row.setMetadata(mapper.treeToValue(x.get("metadata"),ExerciseMetadata.class));
            rows.add(row);
            var e=mock(Exercises.class);
            when(e.getId()).thenReturn(row.getExerciseId());
            when(e.getName()).thenReturn(x.path("name").asText());
            entities.add(e);
        }
        var repo=mock(ExerciseCatalogMetadataRepository.class);
        var exercises=mock(ExerciseRepository.class);
        when(repo.findAll()).thenReturn(rows);
        when(exercises.findAll()).thenReturn(entities);
        when(repo.findAllByStateOrderByExerciseId(State.VERIFIED)).thenReturn(rows);
        when(exercises.findAllById(any())).thenReturn(entities);
        var eligibility=new ExerciseEligibilityFilter(repo,exercises);
        eligibility.technical=mock(TechnicalCatalogue.class);
        var registry=new ProtocolRegistry();
        var opt=new OptPhasePolicy(registry,null);
        var limits=new PrescriptionPolicy("proact-prescription-v1","25,20,20,15,10,5,5",8,12,10,"3,7,2","85,95,80");
        var duration=new SessionDurationCalculator();
        var volume=new MuscleVolumeCalculator();
        var validator=new PrescriptionValidator(opt,limits,duration,volume);
        var planner=new WeeklyPrescriptionPlanner(new ExerciseRanker(limits),duration,volume,validator,limits);
        var engine=new PrescriptionOrchestrator(registry,opt,eligibility,planner,validator,duration,volume);
        var routes=new FitnessRoutes("P7,P8",exercises,null);
        var rule=registry.require("nasm_hipertrofia");
        var v1=context(rule.id(),Goal.HYPERTROPHY,Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of());
        var before=engine.generate(v1);
        assertNotNull(before.plan());
        // Exercise the non-certified engine with this verified snapshot before entering either fixed route.
        verifyWeeklyCatalog(engine, "weekly-fitness-matrix");
        measureWeekly(engine);
        if(Boolean.getBoolean("training.comparison")) compareProposals(engine,eligibility,rows,entities,exercises,mapper);
        for(String id:List.of("P7","P8")){
            var profile=com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest.builder().fitnessRoute(id).build();
            try(var scope=new FitnessScope(routes,profile)){
                var ctx=context(rule.id(),Goal.HYPERTROPHY,id.equals("P7")?Level.MODERATE:Level.HIGH,75,3,EnumSet.allOf(Equipment.class),Set.of());
                var a=routes.require(id);
                assertEquals(a.ids(),engine.currentCandidates(ctx).keySet());
                var base=engine.validateManual(ctx,a.plan());
                var policy=FitnessScope.policy(null);
                var state=RecoveryPolicy.State.READY;
                var assessment=new RecoveryPolicy.Assessment("DEV",state,List.of(),0,Map.of(),null,null,null);
                var preview=new TrainingProgressionService.Preview(assessment,null,base,List.of(),false);
                var weeks=policy.weeks(policy.cycle(ctx,rule,state,3),preview,false,false,ctx,rule,base,plan->engine.validateManual(ctx,plan));
                var review=mock(TrainingPlanResponse.HybridReview.class);
                when(review.weeks()).thenReturn(weeks);
                a.verify(base,review);
            }
        }
        assertEquals(before,engine.generate(v1));
        verify(repo,atLeast(2)).findAll();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(Level.class)
    void guidedSessionReusesValidatedTimeAndDose(Level level) throws Exception {
        fixtures(generalFixtures());
        var context = context("nasm_estabilizacao", Goal.GENERAL_FITNESS, level,45,2,Set.of(),Set.of());
        var result = engine.generate(context);
        var days = result.plan().sessions().stream().map(session ->
                new com.aneto.registo_horas_service.planos.dto.TrainingDay(session.day().name(),
                    session.blocks().stream().flatMap(b -> b.items().stream()).map(item ->
                        TrainingExercise.builder().exerciseId(item.dose().exerciseId()).build()).toList())).toList();
        var guides = GuidedSessionPlanner.build(context,result,days,"NASM",engine.currentCandidates(context));
        for (var day : days) {
            var g=guides.get(day.getDay());
            assertEquals(level.name(),g.level());
            assertEquals(result.sessionSeconds().get(java.time.DayOfWeek.valueOf(day.getDay())),g.totalSeconds());
            assertEquals(g.totalSeconds(),g.phases().stream().mapToInt(p->p.seconds()).sum());
            assertEquals(java.util.stream.IntStream.range(0,day.getExercises().size()).boxed().toList(),
                    g.phases().stream().flatMap(p->p.indices().stream()).sorted().toList());
        }
        var mapper = new ObjectMapper();
        var plan=TrainingPlanResponse.builder().sessionGuides(guides).build();
        assertEquals(guides,mapper.readValue(mapper.writeValueAsBytes(plan),TrainingPlanResponse.class).getSessionGuides());
        assertNull(mapper.readValue("{}",TrainingPlanResponse.class).getSessionGuides());
    }

    @Test
    void guidedCompletionCannotInventSetsOrPhases() {
        var day = new com.aneto.registo_horas_service.planos.dto.TrainingDay("A",
                List.of(TrainingExercise.builder().name("A").sets("1").reps("8").build()));
        var guide = new com.aneto.registo_horas_service.planos.dto.response.SessionGuide(1,"LOW","NASM",400,List.of(
                new com.aneto.registo_horas_service.planos.dto.response.SessionGuide.Phase("WARM_UP",300,"",List.of()),
                new com.aneto.registo_horas_service.planos.dto.response.SessionGuide.Phase("WORK",100,"",List.of(0))));
        String old = "{\"completed\":[]}";
        String payload = """
            {"completed":[],"active":{"donePhases":["WARM_UP"],"entries":[{"name":"A","number":1,"targetReps":"8"}]}}
            """;
        assertNull(PrescriptionSessionContract.check(day,old,payload,guide));
        for(String invalid:List.of("WORK","UNKNOWN","WARM_UP\",\"WARM_UP"))
            assertThrows(IllegalArgumentException.class,()->PrescriptionSessionContract.check(day,old,payload.replace("WARM_UP",invalid),guide));
        assertThrows(IllegalArgumentException.class,()->PrescriptionSessionContract.check(day,old,payload));
    }

    @Test
    void guidedRollbackRetainsOnlyCurrentProgress() throws Exception {
        String old = """
            {"completed":[],"active":{"donePhases":["WARM_UP"],"entries":[]}}
            """.trim();
        var legacy = old.replace("\"donePhases\":[\"WARM_UP\"],", "");
        var mapper = new ObjectMapper();
        assertEquals(mapper.readTree(old), mapper.readTree(PrescriptionSessionContract.retainProgress(old,legacy)));
        String closed = "{\"completed\":[{\"entries\":[]}]}";
        assertTrue(PrescriptionSessionContract.retainProgress(old,closed).contains("WARM_UP"));
        assertEquals(legacy, PrescriptionSessionContract.retainProgress(closed,legacy));
        assertThrows(IllegalArgumentException.class, () ->
                PrescriptionSessionContract.retainProgress(old,old.replace("WARM_UP","WORK")));
    }
}
