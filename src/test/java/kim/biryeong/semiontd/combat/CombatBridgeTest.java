package kim.biryeong.semiontd.combat;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.Arena;
import java.nio.file.Path;
import java.util.Random;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class CombatBridgeTest {
    private static CombatLibrary library;

    @BeforeAll
    static void load() throws Throwable {
        library = new CombatLibrary(Path.of(System.getProperty("semion.combat.library")));
    }

    @Test
    void independentMatchesAdvanceOnceAndRejectStaleAccess() throws Throwable {
        var unit = new CombatMatch.Unit(new java.util.UUID(1, 2), false, 1, 0, 3, 0,
                0, 0, 0, 100, 30, 8, 0, 0, 0, 0);
        var monster = new CombatMatch.Unit(new java.util.UUID(2, 3), true, 1, 0, 10, 30,
                1, 0, 0, 100, 0, 5, 0, 20, 0, 0);
        CombatMatch first = new CombatMatch(library, 2);
        try (first; var second = new CombatMatch(library, 2)) {
            first.spawn(unit, CombatMatch.Skills.NONE);
            first.spawn(monster, CombatMatch.Skills.NONE);
            second.spawn(unit, CombatMatch.Skills.NONE);
            first.step();
            second.step();
            assertEquals(75, first.state(1).health());
            assertEquals(-1, second.state(0).target());
            assertThrows(IndexOutOfBoundsException.class, () -> second.state(1));
            assertThrows(IllegalStateException.class, () -> first.spawn(unit, CombatMatch.Skills.NONE));
            second.spawn(monster, CombatMatch.Skills.NONE);
            for (int i = 0; i < 9; i++) first.step();
            assertEquals(30, first.state(0).reward());
            assertEquals(1, first.state(0).kills());
            first.step();
            assertEquals(0, first.state(0).reward());
            second.step();
            assertEquals(100, second.state(1).health());
            assertTrue(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try { first.step(); return false; } catch (IllegalStateException expected) { return true; }
            }).join());
        }
        assertThrows(IllegalStateException.class, first::step);
        long handle = library.create();
        try (var arena = Arena.ofConfined()) {
            var input = arena.allocate(224, 8);
            var states = arena.allocate(CombatMatch.STATE_BYTES, 8);
            assertEquals(-4, library.step(handle, 2, input, 0, states, 1));
            assertEquals(0, library.step(handle, 1, input, 0, states, 1));
            assertEquals(-4, library.step(handle, 1, input, 0, states, 1));
            assertEquals(0, library.close(handle));
            assertEquals(-3, library.step(handle, 2, input, 0, states, 1));
        }
    }

    private static CombatMatch.Unit fighter(int index, boolean monster, int lane, double x, double damage, int interval) {
        return new CombatMatch.Unit(new java.util.UUID(263, index), monster, lane, 0, interval, 0,
                x, 0, 0, 100, damage, 3, 0, 0, 0, 1);
    }

    @Test
    void replayVolleyKeepsEveryBitOfTheSeedAndPrimaryExclusion() {
        var seeds = new Random(26_030);
        for (int test = 0; test < 128; test++) {
            long seed = switch (test) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> -1L;
                default -> seeds.nextLong();
            };
            try (var match = new CombatMatch(library, 21)) {
                int tower = match.spawn(fighter(0, false, 2, 0, 10, 20), CombatMatch.Skills.NONE);
                int primary = match.spawn(fighter(1, true, 2, 1, 0, 20), CombatMatch.Skills.NONE);
                match.forcedTarget(tower, primary);
                var slots = new java.util.ArrayList<Integer>();
                for (int i = 2; i < 19; i++) {
                    int slot = match.spawn(fighter(i, true, 2, 5, 0, 20), CombatMatch.Skills.NONE);
                    slots.add(slot);
                    match.flags(slot, true, false);
                }
                match.spawn(fighter(19, true, 2, 5.001, 0, 20), CombatMatch.Skills.NONE);
                match.spawn(fighter(20, true, 3, 1, 0, 20), CombatMatch.Skills.NONE);
                match.volley(tower, 3, 2, 80);
                match.volleySeed(tower, seed);
                match.step();
                java.util.Collections.shuffle(slots, new Random(seed));
                assertEquals(40, match.state(tower).damage());
                for (int i = 1; i < 21; i++) {
                    assertEquals(i == 1 || slots.subList(0, 3).contains(i) ? 90 : 100,
                            match.state(i).health(), "seed " + seed + " slot " + i);
                }
            }
        }
    }

    @Test
    void pressurePathIsAtomicAndSharedButOnlyTheRegisteredOwnerGetsProtection() {
        try (var match = new CombatMatch(library, 3)) {
            int turtle = match.spawn(fighter(0, false, 2, 0, 0, 10), CombatMatch.Skills.NONE);
            int same = match.spawn(fighter(1, false, 2, 0, 0, 10), CombatMatch.Skills.NONE);
            int other = match.spawn(fighter(2, false, 2, 0, 0, 10), CombatMatch.Skills.NONE);
            var owner = new java.util.UUID(10, 3);
            double[][] profile = {
                    {match.ownerSlot(owner), 0, 1}, {1, 3, .25}, {-1, 6, 4}, {10, .05, .45},
                    {.35, 100, 10}, {1, 2, .16}, {0, 2, 3}, {3, 0, 40}, {0, 0, 0},
                    {0, 3, 0}, {1, 0, 0}, {3, 0, 0}, {0, 0, 0}
            };
            var path = new java.util.ArrayList<Vec3>();
            for (int i = 65; i >= 0; i--) path.add(new Vec3(i, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> match.atlantis(turtle, profile, 2,
                    List.of(Vec3.ZERO, new Vec3(Double.NaN, 0, 0))));
            assertThrows(IllegalStateException.class, () -> match.atlantis(turtle, profile, 2,
                    java.util.Collections.nCopies(90, Vec3.ZERO)));
            match.atlantis(turtle, profile, 2, path);
            match.atlantis(turtle, profile, 2, path);
            match.owner(same, owner);
            match.step();
            assertEquals(.25, match.state(turtle).pressureField());
            assertEquals(.25, match.state(same).pressureField());
            assertEquals(0, match.state(other).pressureField());
        }
    }

    @Test
    void invalidPairedSkillDoesNotQueueHalfAnAbility() {
        try (var match = new CombatMatch(library, 2)) {
            int tank = match.spawn(fighter(0, false, 2, 0, 0, 10), CombatMatch.Skills.NONE);
            match.spawn(fighter(1, true, 2, 1, 150, 10), CombatMatch.Skills.NONE);
            assertThrows(IllegalArgumentException.class, () -> match.retaliation(tank, 5, 20, 40, 2, -1, 1));
            assertThrows(IllegalArgumentException.class, () -> match.weakeningAura(tank, 5, 20, 40, Double.NaN, .1));
            for (int i = 0; i < 2 * CombatMatch.CONTROLS_PER_SLOT - 1; i++) match.ready(tank);
            assertThrows(IllegalStateException.class, () -> match.retaliation(tank, 5, 20, 40, 2, 40, 1));
            match.ready(tank);
            match.step();
            assertEquals(0, match.state(tank).health());
        }
    }

    @Test
    void controlsUseOneTickAndExposeShieldCooldownAndAttackWindup() {
        try (var match = new CombatMatch(library, 4)) {
            int left = match.spawn(fighter(0, false, 2, -1, 0, 2), CombatMatch.Skills.NONE);
            int right = match.spawn(fighter(1, false, 2, 1, 0, 2), CombatMatch.Skills.NONE);
            int enemy = match.spawn(fighter(2, true, 2, 0, 50, 4), CombatMatch.Skills.NONE);
            match.shield(right, 15, 11);
            match.damageCap(right, .25);
            match.vanguard(right, true);
            match.hitDelay(enemy, 2);
            match.step();
            assertEquals(right, match.state(enemy).target());
            assertEquals(4, match.state(enemy).cooldownTicks());
            assertEquals(2, match.state(enemy).pendingHitTicks());
            match.step();
            assertEquals(100, match.state(right).health());
            match.step();
            assertEquals(75, match.state(right).health());
            assertEquals(0, match.state(right).physicalShield());
            assertEquals(11, match.state(right).magicShield());
            assertEquals(100, match.state(left).health());
            match.ready(enemy);
            match.step();
            match.stun(enemy, 2);
            match.step();
            match.step();
            assertEquals(75, match.state(right).health());
            assertEquals(0, match.state(enemy).pendingHitTicks());
            assertThrows(IllegalArgumentException.class, () -> match.forcedTarget(enemy, enemy));
            assertThrows(IllegalArgumentException.class, () -> match.sharedTarget(enemy, 3));
            assertThrows(IllegalArgumentException.class, () -> match.relocate(left, Double.NaN, 0, 0));
        }
    }

    @Test
    void finalDefenseRetargetsToAttackableEnemiesAcrossLanesAndFreezesPosition() {
        try (var match = new CombatMatch(library, 5)) {
            int owner = match.spawn(fighter(0, false, 1, 0, 10, 4), CombatMatch.Skills.NONE);
            int copy = match.spawn(fighter(1, false, 1, 0, 10, 4), CombatMatch.Skills.NONE);
            int victim = match.spawn(fighter(2, true, 2, 1, 0, 20), CombatMatch.Skills.NONE);
            int far = match.spawn(fighter(3, true, 2, 5, 0, 20), CombatMatch.Skills.NONE);
            int outsider = match.spawn(fighter(4, true, 1, .25, 0, 20), CombatMatch.Skills.NONE);
            for (int i = 0; i < 5; i++) match.defendingTeam(i, i == outsider ? 2 : 1);
            match.sharedTarget(copy, owner);
            match.forcedTarget(owner, far);
            match.step();
            assertEquals(-1, match.state(copy).target());
            match.finalDefense(owner, true);
            match.finalDefense(copy, true);
            match.step();
            assertEquals(far, match.state(owner).target());
            assertEquals(victim, match.state(copy).target());
            assertEquals(90, match.state(victim).health());
            match.flags(victim, true, false);
            match.relocate(far, 2, 0, 0);
            match.sleep(copy, 1);
            match.step();
            assertEquals(90, match.state(far).health());
            assertEquals(-1, match.state(copy).target());
            assertEquals(4, match.state(copy).cooldownTicks());
            assertEquals(100, match.state(outsider).health());
            match.forcedTarget(owner, -1);
            match.sharedTarget(copy, -1);
            match.flags(far, false, true);
            match.step();
            assertEquals(-1, match.state(owner).target());
        }
    }

    @Test
    void movementCommandsResumeAfterStunAndMayReplaceAPathMidMatch() {
        try (var match = new CombatMatch(library, 1)) {
            int monster = match.spawn(new CombatMatch.Unit(new java.util.UUID(0, 1), true, 1, 0, 20, 1,
                    10, 0, 0, 100, 1, 2, 0.5, 0, 0, 0), CombatMatch.Skills.NONE);
            match.addWaypoint(monster, 10, 0, 0);
            match.addWaypoint(monster, 0, 0, 0);
            match.stun(monster, 1);
            match.step();
            assertEquals(10, match.state(monster).x());
            match.step();
            assertEquals(9.5, match.state(monster).x());
            assertEquals(1, match.state(monster).waypoint());
            match.clearPath(monster);
            match.addWaypoint(monster, 9.5, 0, 3);
            match.step();
            assertEquals(0, match.state(monster).waypoint());
            assertEquals(.5, match.state(monster).z());
        }
    }

    @Test
    void malformedCommandBatchRejectsAllSpawnsBeforeAdvancing() throws Throwable {
        long handle = library.create();
        try (var arena = Arena.ofConfined()) {
            var input = arena.allocate(CombatMatch.SPAWN_BYTES, 8);
            var state = arena.allocate(CombatMatch.STATE_BYTES, 8);
            var updates = arena.allocate(CombatMatch.CONTROL_BYTES, 8);
            updates.set(java.lang.foreign.ValueLayout.JAVA_INT, 4, 99);
            assertEquals(-6, library.step(handle, 1, input, 1, state, 1, updates, 1));
            assertEquals(0, library.step(handle, 1, input, 0, state, 1));
            assertThrows(IllegalArgumentException.class,
                    () -> library.step(handle, 2, input, 0, state, 1, state, 1));
        } finally {
            assertEquals(0, library.close(handle));
        }
    }

    @Test
    void projectedProgressAgreesWithServerOnCurvesRetracedPathsAndLargeCoordinates() throws Throwable {
        var random = new Random(2630311L);
        int count = 129;
        try (Arena arena = Arena.ofConfined()) {
            var input = arena.allocate(count * CombatLibrary.INPUT_BYTES, 8);
            var output = arena.allocate(count * CombatLibrary.OUTPUT_BYTES, 8);
            var positions = arena.allocate(count * 40L, 8);
            var path = arena.allocate(32 * 24L, 8);
            var number = java.lang.foreign.ValueLayout.JAVA_DOUBLE;
            for (int i = 0; i < count; i++) input.set(java.lang.foreign.ValueLayout.JAVA_LONG, i * 96L, 35L);
            for (int run = 0; run < 100; run++) {
                double x = run % 2 == 0 ? 12_345_678.25 : -1;
                var start = new net.minecraft.world.phys.Vec3(x, 74, -x);
                var points = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
                for (int i = 0; i < run % 29; i++) {
                    points.add(i % 5 == 0 ? start : start.add(random.nextDouble(-12, 12),
                            random.nextDouble(-5, 5), random.nextDouble(-11, 11)));
                }
                var layout = new kim.biryeong.semiontd.map.LaneRegionLayout(1, start, points, start, null, java.util.List.of());
                var route = layout.pathPoints();
                int index = 0;
                for (var point : route) {
                    long at = 24L * index++;
                    path.set(number, at, point.x);
                    path.set(number, at + 8, point.y);
                    path.set(number, at + 16, point.z);
                }
                double[] expected = new double[count];
                for (int i = 0; i < count; i++) {
                    var point = i < route.size() ? route.get(i) : start.add(random.nextGaussian() * 9,
                            random.nextGaussian() * 5, random.nextGaussian() * 10);
                    positions.set(number, 40L * i, point.x);
                    positions.set(number, 40L * i + 8, point.y);
                    positions.set(number, 40L * i + 16, point.z);
                    expected[i] = layout.progressAt(point);
                }
                assertEquals(0, library.lane(input, output, count, positions, path, route.size()));
                for (int i = 0; i < count; i++) {
                    assertEquals(expected[i], positions.get(number, 40L * i + 24), "path " + run + ", point " + i);
                }
            }
            assertThrows(IllegalArgumentException.class, () -> library.lane(input, output, count, positions, path, 33));
            assertThrows(IllegalArgumentException.class, () -> library.lane(input, output, count, input, path, 2));
        }
    }

    @Test
    void survivalPlanMatchesTheOriginalThroughBreachAndBalanceChanges() {
        var first = new kim.biryeong.semiontd.config.MonsterScalingConfig(true, 12, 6, 3, 5.0, 4.0, true, false);
        var second = new kim.biryeong.semiontd.config.MonsterScalingConfig(true, 7, 2, 1, 2.0, 3.0, false, true);
        for (boolean nativeMode : new boolean[]{false, true}) {
            try (var batch = new CombatBatch(library, nativeMode)) {
                var control = java.util.List.of(monster(false), monster(true));
                var test = java.util.List.of(monster(false), monster(true));
                for (int i = 0; i < 50; i++) {
                    var config = i < 25 ? first : second;
                    var plan = batch.survival().prepare(test, config, i / 5);
                    if (i == 4) {
                        test.getFirst().syncLaneProgress(1.0);
                        control.getFirst().syncLaneProgress(1.0);
                        assertFalse(plan.matches(0, test.getFirst(), config, i / 5));
                    }
                    for (int j = 0; j < 2; j++) {
                        var a = control.get(j);
                        var b = test.get(j);
                        assertEquals(a.tickSurvivalScaling(config, i / 5),
                                b.tickSurvivalScaling(config, i / 5, plan, j));
                        assertEquals(a.health(), b.health());
                        assertEquals(a.attackDamage(), b.attackDamage());
                        assertEquals(a.maxHealth(), b.maxHealth());
                        assertEquals(a.activeTicks(), b.activeTicks());
                        assertEquals(a.laneBreachTicks(), b.laneBreachTicks());
                        assertEquals(a.survivalScalingIntervalTicks(), b.survivalScalingIntervalTicks());
                        assertEquals(a.survivalScalingStacks(), b.survivalScalingStacks());
                    }
                }
                assertNull(batch.failure());
                assertEquals(99, nativeMode ? batch.applied(CombatRule.SURVIVAL) : batch.compared(CombatRule.SURVIVAL));
            }
        }
    }

    private static kim.biryeong.semiontd.entity.monster.Monster monster(boolean income) {
        return new kim.biryeong.semiontd.entity.monster.Monster("scaling", kim.biryeong.semiontd.game.TeamId.RED, 1,
                income ? java.util.Optional.of(java.util.UUID.randomUUID()) : java.util.Optional.empty(),
                java.util.Optional.empty(), 100, 0, 10, kim.biryeong.semiontd.config.AttackKind.MELEE, "minecraft:zombie", 1);
    }

    @Test
    void incompatibleBuffersCannotReachRust() {
        try (Arena arena = Arena.ofConfined()) {
            var input = arena.allocate(96, 8);
            var output = arena.allocate(32, 8);
            assertThrows(IllegalArgumentException.class, () -> library.evaluate(input, output, 2));
            assertThrows(IllegalArgumentException.class, () -> library.evaluate(input, input, 1));
            assertThrows(IllegalArgumentException.class, () -> library.evaluate(input, output.asReadOnly(), 1));
        }
    }

    @Test
    void onlyPreviouslyComparedInputsCanAffectPlay() {
        try (var batch = new CombatBatch(library, true)) {
            double[] args = {1, 2, 3};
            assertNull(batch.lookup(CombatRule.STACK, args));
            batch.observe(CombatRule.STACK, args, new CombatBatch.Result(3), "test");
            assertNull(batch.lookup(CombatRule.STACK, args));
            batch.finishTick();
            assertNull(batch.failure());
            assertEquals(3, batch.lookup(CombatRule.STACK, args).first());
            assertNull(batch.lookup(CombatRule.STACK, new double[]{1, 2, 2}));
            batch.observe(CombatRule.STACK, new double[]{1, 2, 2}, new CombatBatch.Result(3), "simulated-drift");
            batch.finishTick();
            assertTrue(batch.failure().contains("simulated-drift"));
            assertNull(batch.lookup(CombatRule.STACK, args));
        }
    }

    @Test
    void seededDamageAgreesAcrossCapacityBoundaries() {
        Random rng = new Random(0x26_03_1215);
        try (var batch = new CombatBatch(library, false)) {
            for (int i = 0; i < 20000; i++) {
                int type = i % 3;
                double health = rng.nextDouble(1, 5000);
                double maximum = health + rng.nextDouble(500);
                double cap = i % 2 == 0 ? 0 : rng.nextDouble();
                double amount = i % 107 == 0 ? Double.MAX_VALUE : rng.nextDouble(1, 10000);
                double shield = rng.nextDouble(0, 100);
                double armor = rng.nextDouble(-50, 500);
                double resistance = rng.nextDouble(-50, 500);
                double reduction = rng.nextDouble(-0.25, 1.25);
                double defense = type == 1 ? resistance : armor * (1.0 - Math.clamp(reduction, 0.0, 1.0));
                double raw = type == 2 ? amount : amount * 100 / (100 + Math.max(0.0, defense));
                double absorbed = type == 2 ? 0 : Math.min(raw, shield);
                double attempted = cap > 0 ? Math.min(maximum * cap, raw - absorbed) : raw - absorbed;
                var expected = new CombatBatch.Result(attempted, Math.min(health, attempted), absorbed,
                        Math.max(0, health - attempted));
                batch.observe(CombatRule.HIT, new double[]{type, amount, armor, resistance, reduction, shield,
                        health, maximum, cap}, expected, "seeded");
            }
            batch.finishTick();
            assertNull(batch.failure());
            assertEquals(20000, batch.compared(CombatRule.HIT));
            assertEquals(0, batch.applied(CombatRule.HIT));
        }
    }

    @Test
    void monsterOrdersPreserveCooldownAndWaypointBoundariesAcrossFullBatches() throws Throwable {
        int size = 4096;
        try (var arena = Arena.ofConfined()) {
            var input = arena.allocate((long) size * CombatLibrary.INPUT_BYTES, 8);
            var output = arena.allocate((long) size * CombatLibrary.OUTPUT_BYTES, 8);
            var expected = new MonsterOrders.Order[size];
            double[] distances = {0, 1.44, Math.nextUp(1.44), Math.nextDown(4.0), 4, Math.nextUp(4.0), 9, 225};
            for (int i = 0; i < size; i++) {
                int kind = i & 3;
                var request = new MonsterOrders.Input(kind, distances[(i >> 2) & 7], 2,
                        kind == 0 ? 0 : (i >> 5) & 3, 17, kind == 0 ? (i >> 5) & 3 : 0, kind == 0 ? 3 : 0,
                        (i >> 9) * .25 + .01, kind == 0 ? 1.0 : 1.1, (i & 128) != 0, kind != 0 && (i & 256) != 0);
                request.write(input, (long) i * CombatLibrary.INPUT_BYTES);
                expected[i] = request.reference();
            }
            assertEquals(0, library.evaluate(input, output, size));
            for (int i = 0; i < size; i++) {
                var order = expected[i];
                int row = i * CombatLibrary.OUTPUT_BYTES;
                var f64 = java.lang.foreign.ValueLayout.JAVA_DOUBLE;
                assertEquals(order.action().ordinal(), output.get(f64, row));
                assertEquals(order.cooldown(), output.get(f64, row + 8));
                assertEquals(order.waypoint(), output.get(f64, row + 16));
                assertEquals(order.speed(), output.get(f64, row + 24));
            }
        }
    }

    @Test
    void verifiesEveryOperationAgainstABoundaryCase() {
        try (var batch = new CombatBatch(library, true)) {
            batch.observe(CombatRule.HIT, new double[]{0,90,20,0,0,0,100,100,0},
                    new CombatBatch.Result(75,75,0,25), "armor");
            expect(batch, CombatRule.PRIORITY, 137, 0.95, 2, 10, 1, 0.95, 30);
            expect(batch, CombatRule.TRAIT_OUTGOING, 150, 100, 0.25, 0, 1.2);
            expect(batch, CombatRule.INCOMING, 90, 120, 0.25, 0);
            expect(batch, CombatRule.INTERVAL, 4, 8, 1, 1, 0, 0, 4);
            expect(batch, CombatRule.STACK, 7, 5, 4, 7);
            batch.observe(CombatRule.MONSTER_AI, new double[]{1,4,2,1,10,0,0,1,1.1,0,0},
                    new CombatBatch.Result(5,10,0,0), "swing at range");
            batch.observe(CombatRule.MONSTER_TRAVEL, new double[]{0,.125,0,0,0,1,1,0,.5,.5,.75},
                    new CombatBatch.Result(-.5,.125,0,.375), "turn and drag");
            expect(batch, CombatRule.DISPATCH, 0.4 + 4 * 0.05, 5, 1, 0.4, 0.05, 0.4, 5);
            expect(batch, CombatRule.DISPATCH, 2.6, 5, 0, 0.4, 0.05, 0.4, 5);
            batch.observe(CombatRule.EFFECT, new double[]{2,3,2,6}, new CombatBatch.Result(2,6,0,0), "");
            expect(batch, CombatRule.PROGRESS, 1, 0.999, 0.004);
            expect(batch, CombatRule.IN_RADIUS, 1, -3,4,0,0,0,0,25);
            expect(batch, CombatRule.AUGMENT, 30, 20, 0.25, 0.25);
            expect(batch, CombatRule.REWARD, 8, 1,1,1,0.75,0.75,15,0.5);
            expect(batch, CombatRule.FOX_THRESHOLD, 0.5, 0.3, 5, 0.1, 0.5);
            expect(batch, CombatRule.FOX_EXECUTE, 24, 100,25,0.25,10,2,0.25,2,0.25,0.25);
            expect(batch, CombatRule.LEGACY_HEALTH, 80, 1,70,100,110);
            expect(batch, CombatRule.CONDITIONAL, 3, 1,1,1,100,100,1,1,200,0.5,1,1);
            expect(batch, CombatRule.IGNITE, 22, 1,5,2,1,2);
            expect(batch, CombatRule.BROKEN, 0, 0,1,1);
            expect(batch, CombatRule.SPEED, 0.01, 1,0,1);
            batch.observe(CombatRule.MOVE, new double[]{3,4,1}, new CombatBatch.Result(0.6,0.8,0,0), "");
            expect(batch, CombatRule.BIASED_ARMOR, 40, 100,20,1,0.75,1.25);
            expect(batch, CombatRule.DOMINO, 25, 100,20,0.5,0.25);
            expect(batch, CombatRule.COVER, 40, 100,0.8);
            expect(batch, CombatRule.PACK_POWER, 4, 2,1,0);
            expect(batch, CombatRule.ANIMAL_ATTACK, 225, 100,0.5,1.5);
            expect(batch, CombatRule.PACK_LOSS, 2, 4,1,3);
            expect(batch, CombatRule.LORD_DAMAGE, 3, 1,0.25,0.25,2);
            expect(batch, CombatRule.LORD_HEALTH, 600, 100,50,50,0.5,2);
            expect(batch, CombatRule.LORD_CHARGE, 0.5, 5,20,1);
            expect(batch, CombatRule.COUNTDOWN, 0, 1);
            expect(batch, CombatRule.REVIVE, 60, 100,0.6);
            expect(batch, CombatRule.LANE_POSITION, 0, -0.1);
            expect(batch, CombatRule.TRAIT_SLOT, 0.5, 0,1,1,0.5);
            expect(batch, CombatRule.TRAIT_MODIFIER, 1.75, 1,3,0.5,0.5);
            expect(batch, CombatRule.TRAIT_REWARD, 9, 10,50,0.16,0.5);
            expect(batch, CombatRule.TRAIT_TIMING, 15, 0.75,20,1);
            expect(batch, CombatRule.REFUND, 0.75, 0.5,1,0.5);
            expect(batch, CombatRule.FORTITUDE, 0.2, 1,0.4,0.5,1);
            expect(batch, CombatRule.TRANSCENDENCE, 0, -0.3,0.5);
            expect(batch, CombatRule.PRIMARY, .75, 1,50,100,.25,.25,0,1,.25);
            expect(batch, CombatRule.BARRAGE, 3, 1,1,3);
            expect(batch, CombatRule.MASTERY, 1, 1,100,40,.4);
            expect(batch, CombatRule.DESIGNATION, 1.05, 1,1.25);
            expect(batch, CombatRule.ENGAGEMENT, 0, 1,160,160);
            expect(batch, CombatRule.BENEFICIAL, .75, .5,0,.25);
            expect(batch, CombatRule.AUGMENT_HP, 1, .25,.25,0,2,.25);
            expect(batch, CombatRule.AUGMENT_ATTACK, 1, 0,2,.25,0,0,.5,.25,.25,.25,.25);
            expect(batch, CombatRule.AUGMENT_ROLE, 1, 0,.25,.25,2,.25,-.25,.25);
            expect(batch, CombatRule.AUGMENT_DEFENSE, .75, 0,.25,0,.25,0,0,.25);
            expect(batch, CombatRule.STACK_DAMAGE, 18, 10,3,2,2);
            expect(batch, CombatRule.PACK_INTERVAL, 14, 20,2,1.25,3);
            expect(batch, CombatRule.PACK_MITIGATION, 100 * (1 - .95), 100,.6,.6);
            expect(batch, CombatRule.UNDEAD_BOOST, 10, 100,100,10,2);
            expect(batch, CombatRule.ATTACK_BASE, 16, 0,8,2,2,.5,3);
            expect(batch, CombatRule.ATTACK_RANGE, 11, 8,.5,.25,2,1);
            expect(batch, CombatRule.QUEEN_CONVERSION, .7 + 10 * .007, 1,10);
            batch.observe(CombatRule.LORD_HIT, new double[]{100,25,250,.5,0},
                    new CombatBatch.Result(0,0,100,0), "barrier overkill");
            batch.observe(CombatRule.BARRIER, new double[]{25,10,25,20},
                    new CombatBatch.Result(25,20,0,0), "equal strength");
            expect(batch, CombatRule.HEAL, 100, 100,90,25);
            expect(batch, CombatRule.LORD_DEFENSE, .9, 10,.1,.75,.25);
            expect(batch, CombatRule.LORD_SPEED, .75, 10,.1,.5,.25);
            expect(batch, CombatRule.LORD_RANGE, 3, 2,.25,2);
            expect(batch, CombatRule.BARRIER_EXPIRY, 0, 25,10,10);
            expect(batch, CombatRule.LEGACY_STAT, 17, 10,1,7,25);
            expect(batch, CombatRule.LEGACY_ELIGIBLE, 0, 1,1-1e-10,1);
            expect(batch, CombatRule.LEGACY_PROGRESS, .75, 10,20,5,20);
            batch.observe(CombatRule.POWER_CURVE, new double[]{.5,80,.5,.22,1.3,.4,.3},
                    new CombatBatch.Result(1.22,1,.5,0), "surplus floor");
            batch.observe(CombatRule.BATTERY, new double[]{19,2,20,3},
                    new CombatBatch.Result(0,3,0,0), "third stored shot");
            expect(batch, CombatRule.POWER_INTERVAL, 16, 11,.7);
            expect(batch, CombatRule.SURGE, 15, 10,1,2,.5);
            expect(batch, CombatRule.HEART_PERIOD, 12, 24,15,15,1,.5);
            expect(batch, CombatRule.EYE_RAY, 1, 3,1,1,0,3,1);
            batch.observe(CombatRule.PRESSURE_ADD, new double[]{4,32,6,9,10,17,13},
                    new CombatBatch.Result(10,32,13,1), "stronger source");
            expect(batch, CombatRule.PRESSURE_BURST, 26, 13,10,.16,.12,2);
            expect(batch, CombatRule.ZONE_SHARE, .225, .3,.45,2);
            expect(batch, CombatRule.PRESSURE_CHAIN, 0, 3,3,2,12,0);
            expect(batch, CombatRule.PRESSURE_SLOW, .45, 10,.05,.45);
            expect(batch, CombatRule.PRESSURE_TICK, -2, 1,3);
            expect(batch, CombatRule.PRESSURE_GAIN, 5, 3,1.5,1);
            expect(batch, CombatRule.PRESSURE_GAIN, 3, 3,1.5,0);
            expect(batch, CombatRule.PRESSURE_TRANSFER, 3, 7,.5);
            expect(batch, CombatRule.LORD_SEGMENT, 2, 4,2,0,0,8,0);
            expect(batch, CombatRule.LORD_DRAIN, 12, 72,100,.25,.12);
            expect(batch, CombatRule.LORD_CHOP, 135, 45,2,.5,1);
            expect(batch, CombatRule.LORD_GRIP, 104, 60,100,48,.1,2);
            expect(batch, CombatRule.LORD_BLAST, 92, 40,.8,30,2);
            expect(batch, CombatRule.LORD_PULL, .16, 5,5,.16);
            expect(batch, CombatRule.LORD_WAVES, 2, 5,2,5.1);
            expect(batch, CombatRule.LORD_CONE, 1, 1,0,4,1,.5,1);
            expect(batch, CombatRule.LORD_REFUND, 10, 11,12);
            expect(batch, CombatRule.LORD_SCALE, 15, 12,1.25);
            expect(batch, CombatRule.MANA_ADD, 1000, 950,120,1000);
            expect(batch, CombatRule.MANA_LOSS, 47, 50,.05);
            expect(batch, CombatRule.MANA_POWER, 3, 1,.7,1,.6,1.45,3);
            expect(batch, CombatRule.MAGE_RAY, 1, 8,.75,0,1,0,0,8,.75);
            expect(batch, CombatRule.CHILL, 1, .9,.15,1);
            expect(batch, CombatRule.COLD_WAVE, 1, 8,2,1,0,8,4);
            expect(batch, CombatRule.THAW, 125, 500,.25);
            expect(batch, CombatRule.FROST_AURA, .25, 20,5,.05);
            expect(batch, CombatRule.FROST_TRIGGER, 0, 1,1,3,5);
            expect(batch, CombatRule.FROST_DEFENSE, 75, 100,.25);
            expect(batch, CombatRule.FROZEN_FOOD, 30, 20,4,.25);
            expect(batch, CombatRule.QUEEN_HAND, 8607248645L, 1,2,3,4,5,0);
            expect(batch, CombatRule.QUEEN_LOW, 6, 94,0);
            expect(batch, CombatRule.QUEEN_STAT, 1, .2,.75,.2);
            expect(batch, CombatRule.QUEEN_HP, .5, 10,.25,5);
            expect(batch, CombatRule.QUEEN_GROW, 5.5, 5,50,2,5,.05);
            expect(batch, CombatRule.QUEEN_VISUAL, 1, .8,.2);
            expect(batch, CombatRule.QUEEN_PERIOD, 5, 10,.25,.25,.5);
            expect(batch, CombatRule.QUEEN_CARD_HEALTH, 200, 100,.25,300);
            expect(batch, CombatRule.VILLAGE_DELAY, 20, 100,.95,20);
            expect(batch, CombatRule.VILLAGE_CLERIC, 7, 10,.225);
            expect(batch, CombatRule.VILLAGE_BONUS, .25, 6,3,.125,.75);
            expect(batch, CombatRule.VILLAGE_XP, 13, 4,3,1.5,2);
            expect(batch, CombatRule.VILLAGE_AWARD, 19.5, 10,5.5,8,.5,1557);
            expect(batch, CombatRule.VILLAGE_REPUTATION, 0, .25,-.5,100);
            expect(batch, CombatRule.VILLAGE_UPGRADE, 1, 14.9999999,15,0);
            expect(batch, CombatRule.VILLAGE_INHERIT, 1, 5,.5,6,5);
            expect(batch, CombatRule.VILLAGE_CAT, 75, 20,5,2);
            expect(batch, CombatRule.INSECT_MOLT, .8 + 3 * .3, .8, .3, 3, 7);
            expect(batch, CombatRule.INSECT_HP, 171, 90, .95, 2);
            expect(batch, CombatRule.INSECT_TAKEN, 3 * 1.2 * 1.75, 3, 1, .2, .75);
            expect(batch, CombatRule.INSECT_HIT, 10 * (1 - .16) * 1.2, 10, .16, 1.2);
            expect(batch, CombatRule.INSECT_WAIT, 36, 41, 30, 1, 1, .5);
            expect(batch, CombatRule.INSECT_BURST, 42.75, 171, .25);
            expect(batch, CombatRule.INSECT_LARVAE, 1, 2, 8, 7);
            expect(batch, CombatRule.INSECT_HATCH, 0, 32, 40);
            expect(batch, CombatRule.END_RATIO, .125, 25, 200);
            expect(batch, CombatRule.END_ROLLBACK, 0, 10, 21, .5);
            expect(batch, CombatRule.END_STACK, .06, 31, 15, .03, .2);
            expect(batch, CombatRule.END_SPEED, 15, 490, 30, 1, 10, 5, 1, 1);
            expect(batch, CombatRule.END_DAMAGE, 36, 10, 20, 12);
            expect(batch, CombatRule.END_ARMOR, 15, 30, .5);
            expect(batch, CombatRule.END_SPLASH, 3, 5, 1, 3);
            expect(batch, CombatRule.END_BREATH, 1, 12, -1.5, 1, 0, 12, 3);
            expect(batch, CombatRule.END_DURATION, 11, 21, .5);
            expect(batch, CombatRule.WARLOCK_SCALE, 500, 500, 140, 0);
            expect(batch, CombatRule.WARLOCK_PASSIVE, .2, 12, .04, .2);
            expect(batch, CombatRule.WARLOCK_HEALTH, 195, 120, .5, 15);
            expect(batch, CombatRule.WARLOCK_ATTACK, 108.75, 7, 5, 75, .25);
            expect(batch, CombatRule.WARLOCK_SPEED, 5, 11, .5, 15);
            expect(batch, CombatRule.WARLOCK_AWAKEN, 1, 1, 1, .4, .4);
            expect(batch, CombatRule.WARLOCK_RADIUS, 1, 625, 25);
            expect(batch, CombatRule.WARLOCK_HEAL, 30, 240, 210, 30);
            expect(batch, CombatRule.WARLOCK_STACK, .025, 19, 10, .025, .3);
            expect(batch, CombatRule.WARLOCK_ARMOR, 85, 100, .15);
            for (int count = 0; count <= 257; count++) {
                expect(batch, CombatRule.CITY_RESONANCE, Math.min(2.25, count / 224.0 * 2.25), count, 224, 256, 2.25);
            }
            expect(batch, CombatRule.CITY_COMBINED, 2.55, 3, 2.55);
            expect(batch, CombatRule.CITY_INCOME, 175, 100, 1, 1.75);
            expect(batch, CombatRule.CITY_MAGIC, 150, 120, .25);
            expect(batch, CombatRule.CITY_HEALTH, 20, 100, 200, .2, 1);
            expect(batch, CombatRule.CITY_SONIC, 10, 5, 2, 1, 3);
            expect(batch, CombatRule.CITY_PULSE, 320, 160, 160, 160);
            expect(batch, CombatRule.CITY_ARMOR, 80, 100, .2);
            expect(batch, CombatRule.NEUTRAL_TIER, 3, 25);
            expect(batch, CombatRule.NEUTRAL_GROWTH, 1.5, 2, .5);
            expect(batch, CombatRule.NEUTRAL_LIMIT, 15, 500, 15);
            expect(batch, CombatRule.NEUTRAL_REDIRECT, 25, 100, .25);
            expect(batch, CombatRule.NEUTRAL_RESCUE, 80, 150, 200, .4);
            expect(batch, CombatRule.NEUTRAL_ATTACK, 225, 105, 1000, .12);
            expect(batch, CombatRule.NEUTRAL_RANGE, 1, 9, 3, 9);
            expect(batch, CombatRule.NEUTRAL_STOCK, 4, 999, 100, 4);
            expect(batch, CombatRule.NEUTRAL_HATCH, 1, 16, 15, 2, 2);
            expect(batch, CombatRule.NEUTRAL_CHARGE, 3, 2, 39, 0, 40, 3);
            expect(batch, CombatRule.NEUTRAL_RELAY, 200, 100, 2);
            expect(batch, CombatRule.NETHER_DECAY, 200 * (.2 * .75) / 20 * .5, 200, .2, .25, .5, 1);
            expect(batch, CombatRule.NETHER_LOW, 0.375, .25, .7, .5, .75);
            expect(batch, CombatRule.NETHER_SPEED, 0.375, .5, .25, .75, 1);
            expect(batch, CombatRule.NETHER_LIMIT, 19, 20, 50);
            expect(batch, CombatRule.NETHER_STEAL, 0.625, .25, .125, .25, 0);
            expect(batch, CombatRule.NETHER_BOOST, 25, 20, .25);
            expect(batch, CombatRule.NETHER_PHASE, 1, 2, 9, 1);
            expect(batch, CombatRule.RESONANCE_LEVEL, 2, 5, 2, 1, 3, 5);
            expect(batch, CombatRule.RESONANCE_DAMAGE, 200, 80, .5, .5, .5);
            expect(batch, CombatRule.RESONANCE_INTERVAL, 7, 12, .5, .25);
            expect(batch, CombatRule.RESONANCE_REDUCTION, 75, 100, .25);
            expect(batch, CombatRule.RESONANCE_CHARGE, 0, 2, 3);
            expect(batch, CombatRule.RESONANCE_POWER, 150, 60, 2.5);
            expect(batch, CombatRule.RESONANCE_HEALTH, 90, 60, 100, 150);
            expect(batch, CombatRule.RESONANCE_REMOTE, 0.5, 3, 3, .5);
            expect(batch, CombatRule.RESONANCE_CYCLE, 2, 300, 120);
            expect(batch, CombatRule.ILLAGER_BUFF, 0.6, 12, .06, .6);
            expect(batch, CombatRule.ILLAGER_GAUGE, 100, 99, 6, 100);
            expect(batch, CombatRule.ILLAGER_VOLLEY, 2, 49, 55, 50);
            expect(batch, CombatRule.ILLAGER_REMAINDER, 4, 49, 55, 50);
            expect(batch, CombatRule.ILLAGER_MULTIPLIER, 3.5, .25, .5, .75, .75, .25);
            expect(batch, CombatRule.ILLAGER_FORCE, 1, 3, 0, 4, 5);
            expect(batch, CombatRule.ILLAGER_MARK, 1.25, .5, .25, .5);
            expect(batch, CombatRule.ILLAGER_ACTIVE, 0, 80, 80, 1);
            expect(batch, CombatRule.ILLAGER_POWER, 18, 12, 1.5);
            expect(batch, CombatRule.OCEAN_ROOT, 2, 1000, 1000, 250);
            expect(batch, CombatRule.OCEAN_STACK, 0.75, 2, .5);
            for (int sources = 2; sources <= 64; sources++) {
                double decay = .6;
                double expected = (1 - Math.pow(decay, sources)) / (sources * (1 - decay));
                expect(batch, CombatRule.OCEAN_STACK, expected, sources, decay);
            }
            expect(batch, CombatRule.OCEAN_SUPPLY, 5, 10, 1, 1750, 1000, 2500);
            expect(batch, CombatRule.OCEAN_COST, 6, 3, 1, 2);
            expect(batch, CombatRule.OCEAN_TIDE, 1, 240, 240, 80);
            expect(batch, CombatRule.OCEAN_LOSS, 30, 50, 100, .2);
            expect(batch, CombatRule.OCEAN_PERIOD, 40, 16, .6);
            expect(batch, CombatRule.OCEAN_TRANSFER, 12, 60, 24, 2);
            expect(batch, CombatRule.OCEAN_CHARGE, 2, 60, 30);
            expect(batch, CombatRule.OCEAN_REDUCTION, 15, 20, .25);
            expect(batch, CombatRule.OCEAN_DAMAGE, 4, .75, 2, 2);
            expect(batch, CombatRule.ARMY_RANK, 2, 5, 2, 5, 9);
            expect(batch, CombatRule.ARMY_GAIN, 3, 2.5);
            expect(batch, CombatRule.ARMY_SERVICE, 12, 9, 3);
            expect(batch, CombatRule.ARMY_DAMAGE, 45, 100, .4, .125);
            expect(batch, CombatRule.ARMY_MEDAL, 1, 28, 20, .05);
            expect(batch, CombatRule.ARMY_GUARD, 15, 20, .25);
            expect(batch, CombatRule.ARMY_POWER, 15, 10, 1.5);
            expect(batch, CombatRule.ARMY_REFUND, 0.875, .75, .5);
            expect(batch, CombatRule.ARMY_WITHIN, 1, 3, 4, 5);
            expect(batch, CombatRule.ARMY_CYCLE, 0, 2, 3);
            expect(batch, CombatRule.ARMY_TICKET, 1, 0, 4, 5);
            expect(batch, CombatRule.DREAM_STACK, 10, 8, 3, 10);
            expect(batch, CombatRule.DREAM_WAKE, 1, 40, 100, .4);
            expect(batch, CombatRule.DREAM_EFFECT, 1.5, 4, .25, 1.5);
            expect(batch, CombatRule.DREAM_BONUS, 25, 100, .25);
            expect(batch, CombatRule.DREAM_POWER, 15, 10, .5);
            expect(batch, CombatRule.DREAM_GUARD, 75, 100, .25);
            expect(batch, CombatRule.DREAM_COUNT, 1, 6, 3);
            expect(batch, CombatRule.DREAM_ABSORB, 3, 100, .03);
            expect(batch, CombatRule.DREAM_ATTACK, 14, 10, 4);
            expect(batch, CombatRule.DREAM_EXECUTE, 12000, 12);
            expect(batch, CombatRule.FOX_ABSORB, 90, 70, 60, 1.5, 80, .5);
            expect(batch, CombatRule.FOX_RESOLVE, 250, 100, 100, .25, 1.6, 50);
            expect(batch, CombatRule.FOX_POST, 1.5, 30, .05, 2);
            expect(batch, CombatRule.FOX_REDUCTION, 0.25, 6, .05, .55);
            expect(batch, CombatRule.FOX_INCOMING, 60, 100, .2, .25);
            expect(batch, CombatRule.FOX_RECOIL, 50, 450, 1000, .15, .4);
            expect(batch, CombatRule.FOX_HEAL, 25, 60, 100, 175, .30, 2);
            expect(batch, CombatRule.FOX_GROWTH, 1.5, 11, .05);
            expect(batch, CombatRule.FOX_ARMOR, 2, 11, 5);
            expect(batch, CombatRule.FOX_ECHO, 2, 5, 4, .25);
            expect(batch, CombatRule.FOX_BREAK, 1, 20, 100, .2);
            expect(batch, CombatRule.FOX_SCALE, 40, 80, .5);
            expect(batch, CombatRule.DEV_MILESTONE, 2, 5, 3, 5, 7);
            expect(batch, CombatRule.DEV_PATCH, 0.75, .25, 1, 1, 3);
            expect(batch, CombatRule.DEV_DROP, 0.75, 1, 4);
            expect(batch, CombatRule.DEV_HP, 150, 100, .25, 1, 1.2, 1);
            expect(batch, CombatRule.DEV_RANGE, 6, 4, 0, 0.5, 1.5, 2);
            expect(batch, CombatRule.DEV_INTERVAL, 16, 20, .25, 1, 1, 1, 1, 0);
            expect(batch, CombatRule.DEV_DAMAGE, 30, 8, .25, 1.5, 2, 1);
            expect(batch, CombatRule.DEV_EDGE, 1.5, 1, .5);
            expect(batch, CombatRule.DEV_SPREAD, 1.25, .75, .5);
            expect(batch, CombatRule.DEV_OVERFLOW, 1, 32, 10, 3, .1);
            expect(batch, CombatRule.DEV_MITIGATE, 60, 80, .25);
            expect(batch, CombatRule.DEV_RECOVER, 1, 50, 25, 100, .25);
            expect(batch, CombatRule.DEV_CHANCE, 1, 5, .25);
            expect(batch, CombatRule.DEV_SPLASH, 25, 50, .5);
            expect(batch, CombatRule.DEV_PRIORITY, 100, 60, 20, 30, 10, 40);
            expect(batch, CombatRule.LEGION_DUE, 21, 1, 40, 2);
            expect(batch, CombatRule.LEGION_SCALE, 25, 100, .25);
            expect(batch, CombatRule.LEGION_DURABILITY, 0.01, 0, 0.7);
            expect(batch, CombatRule.LEGION_PERIOD, 3, 5, .5);
            expect(batch, CombatRule.LEGION_AGGRO, 35, 30, 5);
            expect(batch, CombatRule.LEGION_POWER, 1.5, 2, .25);
            expect(batch, CombatRule.LEGION_HASTE, 14, 20, 1.5);
            expect(batch, CombatRule.LEGION_STACK, 5, 5, 5);
            expect(batch, CombatRule.LEGION_SAVE, 90, 60, 100, .3);
            expect(batch, CombatRule.LEGION_MERGE, 60, 90, 100, 150);
            expect(batch, CombatRule.LEGION_OUTGOING, 120, 80, .5, 3);
            expect(batch, CombatRule.LEGION_VISUAL, 2.5, 2, 5, .05);
            expect(batch, CombatRule.LEGION_RADIUS, 1, 3, 4, 0, 5);
            expect(batch, CombatRule.LEGION_NORM, 1.25, 100, 80);
            expect(batch, CombatRule.PIRATE_SCALE, 120, 80, 1.5);
            expect(batch, CombatRule.PIRATE_STEP, 2, 333, 75, .5);
            expect(batch, CombatRule.PIRATE_LOST, 75, 500, 200, .25);
            expect(batch, CombatRule.PIRATE_PERIOD, 10, 15, 1000, .05, 1);
            expect(batch, CombatRule.PIRATE_RICH, 0.5, 1099, .05, 2);
            expect(batch, CombatRule.PIRATE_REACH, 15, 5, 10);
            expect(batch, CombatRule.PIRATE_REWARD, 135, 90, .5);
            expect(batch, CombatRule.PIRATE_GUARD, 0.1, .09, .02, .1);
            expect(batch, CombatRule.PIRATE_DIST, 25, 3, 0, 4);
            expect(batch, CombatRule.PIRATE_ROUNDS, 4, 8, 5, 1);
            expect(batch, CombatRule.PIRATE_DELAY, 8, 2, 4);
            expect(batch, CombatRule.PIRATE_LEFT, 11, 12, 1);
            expect(batch, CombatRule.AGENCY_POWER, 15, 10, .5);
            expect(batch, CombatRule.AGENCY_BLOCK, 35, 100, .8, .65);
            expect(batch, CombatRule.AGENCY_PERIOD, 14, 17, .25);
            expect(batch, CombatRule.AGENCY_WALK, .375, .2, .25);
            expect(batch, CombatRule.AGENCY_RANGE, 11, 9, 2);
            expect(batch, CombatRule.AGENCY_AREA, 12, 15, .8);
            expect(batch, CombatRule.AGENCY_COPIES, 1.5, 3, .25, 2, 2.5);
            expect(batch, CombatRule.AGENCY_POLICY, .5, 2, .25);
            expect(batch, CombatRule.AGENCY_DENSE, .3, 32, .015, .3);
            expect(batch, CombatRule.AGENCY_CARRY, 89, 81, 100, .08);
            expect(batch, CombatRule.AGENCY_SLOW, .6, .4, .3, .6);
            expect(batch, CombatRule.AGENCY_LINK, 1, 39, 180, 40, 160);
            expect(batch, CombatRule.AGENCY_WARD, 25, 4, 0, 3);
            expect(batch, CombatRule.AGENCY_EXTRA, 6, 7);
            expect(batch, CombatRule.ENGINEER_BOOST, 1.5, 6, 5, .1);
            expect(batch, CombatRule.ENGINEER_TIER, 1.3, 3, .1);
            expect(batch, CombatRule.ENGINEER_SHOT, 1.2, 50, .01, .2);
            expect(batch, CombatRule.ENGINEER_DOOR, .4, 500, .001, .4);
            expect(batch, CombatRule.ENGINEER_SLOW, .8, .5, 375, .001, .8);
            expect(batch, CombatRule.ENGINEER_EXTRA, 8, 81, 10, 20);
            expect(batch, CombatRule.ENGINEER_REDUCE, 60, 100, .4);
            expect(batch, CombatRule.ENGINEER_STEP, .18, 3, .18);
            expect(batch, CombatRule.ENGINEER_DIST, 25, 3, 4);
            expect(batch, CombatRule.ENGINEER_FIRE, 36, 15, 2, 1.2, 1);
            expect(batch, CombatRule.ENGINEER_SCALE, 9, 18, .5);
            expect(batch, CombatRule.ENGINEER_GAP, 12, 4, 4, 2);
            expect(batch, CombatRule.ENGINEER_RAD, 6.25, 2.5);
            expect(batch, CombatRule.HERO_GAIN, 1.25, 10, .025);
            expect(batch, CombatRule.HERO_FOCUS, 0.4, 8, .08, .4);
            expect(batch, CombatRule.HERO_ARMOR, 72, 100, .2, .2, .5);
            expect(batch, CombatRule.HERO_HEALTH, 375, 200, 100, 1.25);
            expect(batch, CombatRule.HERO_RATIO, .25, 50, 200);
            expect(batch, CombatRule.HERO_CYCLE, 7, 12, 5);
            expect(batch, CombatRule.HERO_EDGE, 36, 12, 2, 1.5);
            expect(batch, CombatRule.HERO_BOW, 30, 5000, 10, 1.5, 1);
            expect(batch, CombatRule.HERO_SCALE, 54, 36, 1.5);
            expect(batch, CombatRule.HERO_PIERCE, 36, 50, 1.25, .6, 1.5);
            expect(batch, CombatRule.HERO_ALIGN, 1, 7, 1.5, 12, 3);
            expect(batch, CombatRule.HERO_COVER, 25, 3, 0, 4);
            expect(batch, CombatRule.HERO_SHARE, 12, 48, .25);
            expect(batch, CombatRule.HERO_REACH, 9, 3);
            expect(batch, CombatRule.HERO_BONUS, 15, 12, .25);
            expect(batch, CombatRule.PLANT_GROW, 0.5, 60, .01, .5);
            expect(batch, CombatRule.PLANT_FIELD, 0.6, 60, .01, 0);
            expect(batch, CombatRule.PLANT_POWER, 40, 10, .5, .5, 2);
            expect(batch, CombatRule.PLANT_THORN, 17, 50, .3, 2);
            expect(batch, CombatRule.PLANT_HURT, 6, 200, .03);
            expect(batch, CombatRule.PLANT_CAST, 14, 18, .35, 1);
            expect(batch, CombatRule.PLANT_BURN, 5, 1000, .01, 10);
            expect(batch, CombatRule.PLANT_SHARE, 2.5, 10, .25);
            expect(batch, CombatRule.PLANT_BLAST, 55, 10, 0, 2, 140, .25, 0);
            expect(batch, CombatRule.PLANT_STEP, 0.25, 8, 32);
            expect(batch, CombatRule.PLANT_OVERLAP, 2, 4, .5);
            expect(batch, CombatRule.PLANT_RADIUS, 5.0625, 2.25);
            expect(batch, CombatRule.PLANT_HEIGHT, 120, 100, .2);
            expect(batch, CombatRule.PLANT_CYCLE, 2, .1, .2, 2);
            expect(batch, CombatRule.PLANT_POOL, 6, 24, .5, 2);
            expect(batch, CombatRule.BOSS_DAMAGE, 81, 18, 6, .1, 1, 3);
            expect(batch, CombatRule.BLUEPRINT_HIT, 180, 40, 1, 4, .25, .5, 1, .5, .25, 0, .1, 2);
            expect(batch, CombatRule.BLUEPRINT_FOCUS, 75, 50, 2, .25);
            expect(batch, CombatRule.BLUEPRINT_FRENZY, 5, 9, 2, .5);
            expect(batch, CombatRule.BLUEPRINT_GUARD, 45, 80, .25, .25);
            expect(batch, CombatRule.BLUEPRINT_POISON, 10, 80, .5, 99, 20);
            expect(batch, CombatRule.BLUEPRINT_PUSH, 0, .1, 3, 20);
            expect(batch, CombatRule.BLUEPRINT_SCALE, 12.5, 25, .5);
            expect(batch, CombatRule.BLUEPRINT_ROLL, 0, .25, .25);
            expect(batch, CombatRule.BLUEPRINT_STACK, 4, 4, 4);
            expect(batch, CombatRule.BLUEPRINT_REPEAT, 1, 3, 3);
            expect(batch, CombatRule.BLUEPRINT_FUSION, 0, 2, 5, 2, 5);
            expect(batch, CombatRule.PET_GRANT, 10, 20, 2);
            expect(batch, CombatRule.PET_WALK, 3, 1, .5, 0, 4);
            expect(batch, CombatRule.PET_GAIN, 100, 96, 10, 100);
            expect(batch, CombatRule.PET_GROWTH, 1.4, 100, .004);
            expect(batch, CombatRule.PET_PACK, .16, 3, .08);
            expect(batch, CombatRule.PET_POWER, 6, 1, 2, 1, 1);
            expect(batch, CombatRule.PET_HEALTH, 240, 100, 2, .2);
            expect(batch, CombatRule.PET_RESCALE, 75, 50, 100, 150);
            expect(batch, CombatRule.PET_TAKEN, 80, 100, .2);
            expect(batch, CombatRule.PET_SPLASH, 30, 100, .30);
            expect(batch, CombatRule.PET_HEAL, 20, 40, .5);
            expect(batch, CombatRule.GAMBLE_VALUE, 20,100,-100);
            expect(batch, CombatRule.GAMBLE_CLAMP, -8,-20,-8,500);
            expect(batch, CombatRule.GAMBLE_INSURANCE, -32,-40,1,.2);
            expect(batch, CombatRule.GAMBLE_SCORE, -80,-40,2);
            expect(batch, CombatRule.GAMBLE_PARITY, 70,1,3,70,40);
            expect(batch, CombatRule.GAMBLE_DOUBLE, 300,6,6,150);
            expect(batch, CombatRule.GAMBLE_SLOT, 12,5,5,5);
            expect(batch, CombatRule.GAMBLE_SHARE, .25,15,5);
            expect(batch, CombatRule.GAMBLE_MAGIC, 14,5,.2,3,5);
            expect(batch, CombatRule.GAMBLE_SYMBOL, 2.5,2);
            expect(batch, CombatRule.GAMBLE_DIE, 2.25,6);
            for (int first = 0; first < 52; first++) {
                for (int second = first + 1; second < 52; second++) {
                    for (int third = second + 1; third < 52; third++) {
                        var hand = kim.biryeong.semiontd.tower.gamble.GamblePoker.evaluate(first, second, third);
                        expect(batch, CombatRule.GAMBLE_HAND, hand.kind().ordinal() * 100 + hand.score(), first, second, third);
                        expect(batch, CombatRule.GAMBLE_HEALTH, hand.healthBonus(875, 170.0 / 3, 620, 1170),
                                hand.score(), 875, 170.0 / 3, 620, 1170);
                    }
                }
            }
            expect(batch, CombatRule.GAMBLE_HEALTH, 1170,60,1000,56,620,1170);
            for (double threshold : new double[]{0, 140, 150, 3000}) {
                for (double scale : new double[]{0, 20, 25, 500}) {
                    for (int i = 0; i < 800; i++) {
                        double raw = i * 7.31;
                        expect(batch, CombatRule.END_SCALE,
                                kim.biryeong.semiontd.tower.LogarithmicScaling.logarithmicBonus(raw, threshold, scale),
                                raw, threshold, scale);
                    }
                }
            }
            batch.observe(CombatRule.SKIN_LOSS, new double[]{5,11,15},
                    new CombatBatch.Result(1,1,0,0), "skin pulse");
            batch.observe(CombatRule.LAST_STAND, new double[]{99.99999999,100,0,0},
                    new CombatBatch.Result(99,1,0,0), "float lethal");
            batch.observe(CombatRule.DEATH_COUNTER, new double[]{4,5},
                    new CombatBatch.Result(0,1,0,0), "fifth death");
            var formation = batch.formations();
            formation.write(0, 0, 0, 0, 0, 4, 4, 1, 4, 5, 1,
                    true, true, true, false, true, true, true, true, true);
            formation.write(1, 0, 0, 4, 0, 4, 4, 1, 5, 5, 2,
                    true, true, true, true, true, true, true, true, true);
            var board = new FormationBatch.Board(java.util.List.of(
                    new FormationBatch.Opening(true, true, false, true),
                    new FormationBatch.Opening(false, true, false, false)), 1, 1.0);
            assertEquals(board, formation.resolve(2, () -> board));
            batch.observe(CombatRule.SURVIVAL, new double[]{599,599,19,100,600,600,20,1,1},
                    new CombatBatch.Result(600,600,0,1), "breach");
            batch.finishTick();
            assertNull(batch.failure());
            for (var rule : CombatRule.values()) {
                assertTrue(batch.compared(rule) > 0, rule::name);
            }
        }
    }

    private static void expect(CombatBatch batch, CombatRule rule, double expected, double... args) {
        batch.observe(rule, args, new CombatBatch.Result(expected), rule.name());
    }
}
