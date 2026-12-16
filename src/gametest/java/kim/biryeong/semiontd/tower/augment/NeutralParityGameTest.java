package kim.biryeong.semiontd.tower.augment;

import static kim.biryeong.semiontd.tower.augment.AugmentTowerGameTest.*;
import static kim.biryeong.semiontd.tower.augment.AugmentTowers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class NeutralParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";

    private record Frame(double health, double max, long tier, long charges, long discharged, long stock,
                         long fired, double special, boolean hatched, long successes, long links, long chargesSent,
                         long triggers, long rescued, double absorbed, long explosions, long cooldown, List<Double> hp) {}

    @GameTest(structure = ARENA)
    public void automaticGrowthDamageLimitAndHealthAfterTransfer(GameTestHelper helper) {
        for (boolean pack : List.of(false, true)) {
            for (int round : new int[]{5, 14, 15, 24, 25}) {
                for (var type : AugmentTowers.all()) {
                    var result = CombatReplay.compare(type.id() + "/" + round, () -> growth(helper, type, round, pack));
                    if (result.tier() != tierForRound(round) || result.health() != result.max() - 10
                            - (type == FOLDING_BARRICADE ? 15 : 0)) {
                        throw new AssertionError("Unexpected growth " + type.id() + " " + result);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void linkedPairsHealingOrderAndGuardianTransfer(GameTestHelper helper) {
        for (boolean pack : List.of(false, true)) {
            for (var type : List.of(PULSE_RELAY, BARRIER_CORE, EMERGENCY_BELL)) {
                var frames = CombatReplay.compare(type.id(), () -> support(helper, type, pack));
                var last = frames.getLast();
                if (type == EMERGENCY_BELL && last.rescued() != 3
                        || type == BARRIER_CORE && (last.absorbed() != (pack ? 25 : 35) || last.links() != 3)
                        || type == PULSE_RELAY && (last.chargesSent() < 2 || last.triggers() < 2)) {
                    throw new AssertionError("Expected active support " + type.id() + " " + last);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void tieredAttacksAndCocoonPreparation(GameTestHelper helper) {
        for (boolean pack : List.of(false, true)) {
            for (var type : List.of(GIANT_HUNTER, STARLIGHT_COCOON, ORDNANCE_FACTORY)) {
                for (int variant : new int[]{0, 1, 2}) {
                    var trace = CombatReplay.compare(type.id() + "/" + variant,
                            () -> offensive(helper, type, variant, pack));
                    var last = trace.getLast();
                    if (type == STARLIGHT_COCOON && last.hatched() != (variant >= (pack ? 2 : 1))
                            || type == ORDNANCE_FACTORY && last.fired() != (variant == 1 ? 0 : 1)
                            || type == GIANT_HUNTER && last.hp().get(1) >= 10000) {
                        throw new AssertionError("Missing special attack " + type.id() + " " + last);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void fullCapacitorSurvivesAShieldedHit(GameTestHelper helper) {
        for (boolean pack : List.of(false, true)) {
            var trace = CombatReplay.compare("capacitor", () -> offensive(helper, CAPACITOR_POST, 0, pack));
            if (trace.get(119).charges() != 3 || trace.get(120).charges() != 3
                    || trace.getLast().discharged() != 1 || trace.getLast().charges() != 0) {
                throw new AssertionError("Charges " + trace.get(120) + " / " + trace.getLast());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void groundEffectsFilterTriggersAndDeduplicateHits(GameTestHelper helper) {
        for (int x = 0; x <= 12; x++) for (int z = 0; z <= 14; z++) {
            helper.getLevel().setBlockAndUpdate(helper.absolutePos(new BlockPos(x, 1, z)), Blocks.STONE.defaultBlockState());
        }
        for (boolean pack : List.of(false, true)) {
            var trace = CombatReplay.compare("workshop", () -> workshop(helper, pack));
            if (trace.getFirst().explosions() != 0 || trace.getLast().explosions() != 2
                    || trace.getLast().hp().getFirst() >= 1000 || trace.getLast().hp().get(2) != 1000) {
                throw new AssertionError("Unexpected ground effects " + trace.getLast());
            }
        }
        helper.succeed();
    }

    private static AugmentConfig packConfig() {
        return new AugmentConfig(true, true, null, Map.of(
                augmentId(PULSE_RELAY), Map.of("chargedDamageRatio", .5),
                augmentId(BARRIER_CORE), Map.of("redirectRatio", .25),
                augmentId(EMERGENCY_BELL), Map.of("healRatio", .25, "healCap", 90.),
                augmentId(GIANT_HUNTER), Map.of("bossMaxHealthDamageRatio", .02, "maxHealthDamageRatio", .08),
                augmentId(CAPACITOR_POST), Map.of("chargeDamage", 70.),
                augmentId(AMBUSH_WORKSHOP), Map.of("mineDamage", 100., "mineTargets", 2.),
                augmentId(STARLIGHT_COCOON), Map.of("hatchWaves", 2., "hatchedDamage", 110., "hatchedHealth", 600.),
                augmentId(ORDNANCE_FACTORY), Map.of("shellDamage", 120., "shellTargets", 5.)), null);
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final PlayerLane lane;
        final CombatMatch match;
        final AugmentTower tower;
        final SemionTowerEntity body;
        final TowerBalanceConfig original = TowerBalanceRuntime.current();
        final List<Frame> trace = new ArrayList<>();
        final List<Tower> friends = new ArrayList<>();
        final List<SemionMonsterEntity> enemies = new ArrayList<>();
        int round;

        Scene(GameTestHelper helper, TowerType type, boolean pack) {
            this.helper = helper;
            lane = lane(helper);
            var defaults = TowerBalanceConfig.defaultConfig();
            var stats = new java.util.LinkedHashMap<>(defaults.towers());
            if (pack) for (var t : List.of(BARRIER_CORE, FOLDING_BARRICADE)) {
                var s = defaults.statsFor(t);
                stats.put(t.id(), new TowerBalanceConfig.TowerStats(s.mineralCost(), t == BARRIER_CORE ? 700. : 180.,
                        s.range(), s.damage(), s.attackIntervalTicks(), s.aggroPriority()));
            }
            var balance = new TowerBalanceConfig(stats, defaults.upgradeCosts(), defaults.abilities());
            TowerBalanceRuntime.apply(balance);
            ProductionTowerCatalogs.reloadBuiltIns(balance);
            kim.biryeong.semiontd.tower.ProductionTowerCatalog.registerStarter(NORMAL_A);
            kim.biryeong.semiontd.tower.ProductionTowerCatalog.registerStarter(NORMAL_B);
            lane.assignAugmentSnapshot(new AugmentSnapshot(pack ? packConfig() : AugmentConfig.defaults(), List.of()));
            tower = augment(lane, type, pos(helper, 6, 1, 10));
            body = tower.runtimeEntity(lane).orElseThrow();
            match = CombatRuntime.enabled() ? CombatRuntime.match(24) : null;
        }

        void start(int round) {
            this.round = round;
            if (match != null) {
                match.augmentTower(unit(tower, body), tower, round);
                for (var ally : friends) {
                    var e = ((EntityBackedTower) ally).runtimeEntity(lane).orElseThrow();
                    int slot = match.spawn(unit(ally, e), CombatMatch.Skills.NONE);
                    int order = (int) friends.stream().filter(t -> t.logicalId().compareTo(ally.logicalId()) < 0).count();
                    match.augmentAlly(slot, ally, order);
                }
            }
            tower.markWaveStarted(round);
            tower.onWaveStarted(lane, round);
        }

        CombatMatch.Unit unit(Tower t, SemionTowerEntity e) {
            var type = t.type();
            int school = type.primaryDamageType() == kim.biryeong.semiontd.entity.monster.DamageType.MAGIC ? 1 : 0;
            return new CombatMatch.Unit(e.getUUID(), false, 1, school, type.attackIntervalTicks(), 0, e.getX(),
                    e.getY(), e.getZ(), type.maxHealth(), type.damage(), type.range(), 0, 0, 0, t.aggroPriority());
        }

        SemionMonsterEntity enemy(Vec3 at, double hp, String id) {
            var e = monster(helper, lane, at, id, hp);
            e.runtimeMonster().syncLaneProgress(enemies.isEmpty() ? .95 : .05);
            enemies.add(e);
            return e;
        }

        void spawnEnemies(double attack, int target) {
            if (match == null) return;
            for (int i = 0; i < enemies.size(); i++) {
                var e = enemies.get(i);
                var m = e.runtimeMonster();
                int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0,
                        e.getX(), e.getY(), e.getZ(), m.maxHealth(), i == 0 ? attack : 0, 8, 0, 0, 0,
                        m.targetPriorityScore()), CombatMatch.Skills.NONE);
                if (attack > 0 && i == 0) match.forcedTarget(slot, target);
                else match.sleep(slot, 500);
            }
            syncFlags();
        }

        void syncFlags() {
            if (match == null) return;
            for (int i = 0; i < enemies.size(); i++) {
                var e = enemies.get(i);
                int order = (int) enemies.stream().filter(t -> t.runtimeMonster().logicalId()
                        .compareTo(e.runtimeMonster().logicalId()) < 0).count();
                match.augmentEnemy(1 + friends.size() + i, e, order);
            }
        }

        void step() {
            var info = tower.telemetrySample(round, trace.size(), 1, "TICK");
            var o = tower instanceof OffensiveAugmentTower a ? a : null;
            var hp = new ArrayList<Double>();
            friends.forEach(t -> hp.add(t.health()));
            enemies.forEach(e -> hp.add(e.runtimeMonster().health()));
            var expected = new Frame(tower.health(), tower.currentMaxHealth(), tower.growthTier(),
                    o == null ? 0 : o.charges(), number(info.capacitorChargedShots()), o == null ? 0 : o.preparedShells(),
                    number(info.ordnanceShellsFired()), o == null ? 0 : o.specialDamageDealt(), o != null && o.hatched(),
                    o == null ? 0 : o.successes(), tower.linkCount(), number(info.relayCharges()), number(info.relayTriggers()),
                    tower.rescuedCount(), info.barrierAbsorbed() == null ? 0 : info.barrierAbsorbed(),
                    number(info.mineExplosions()), tower.cooldownTicksRemaining(), hp);
            trace.add(expected);
            if (match == null) return;
            match.step();
            var out = match.state(0);
            var n = out.neutral();
            var actualHp = new ArrayList<Double>();
            for (int i = 1; i <= hp.size(); i++) actualHp.add(match.state(i).health());
            var actual = new Frame(out.health(), out.effectiveMaxHealth(), n.tier(), n.charges(), n.discharged(),
                    n.shells(), n.fired(), n.special(), n.hatched(), n.successes(), n.linked(), n.generated(),
                    n.triggered(), n.healed(), n.absorbed(), n.explosions(), n.cooldown(), actualHp);
            if (!expected.equals(actual)) {
                throw new AssertionError(tower.type().id() + " round " + round + " tick " + trace.size()
                        + " java=" + expected + " rust=" + actual);
            }
        }

        private long number(Long value) { return value == null ? 0 : value; }

        @Override public void close() {
            try {
                if (match != null) match.close();
                enemies.forEach(SemionMonsterEntity::discard);
                cleanup(lane);
            } finally {
                TowerBalanceRuntime.apply(original);
                ProductionTowerCatalogs.reloadBuiltIns(original);
            }
        }
    }

    private static Frame growth(GameTestHelper helper, TowerType type, int round, boolean pack) {
        try (var s = new Scene(helper, type, pack)) {
            health(s.lane, s.tower, s.tower.currentMaxHealth() - 10);
            s.start(round);
            s.tower.tick(s.lane);
            if (type == FOLDING_BARRICADE) {
                s.enemy(s.body.position().add(1, 0, 0), 1000, "hit");
                s.spawnEnemies(500, 0);
                s.body.applyTransferredDamage(500);
            }
            s.step();
            return s.trace.getFirst();
        }
    }

    private static List<Frame> support(GameTestHelper helper, TowerType type, boolean pack) {
        try (var s = new Scene(helper, type, pack)) {
            var goals = new ArrayList<TowerAttackMonsterGoal>();
            for (int i = 0; i < 4; i++) {
                var ally = ordinary(s.lane, i < 2 ? NORMAL_A : NORMAL_B, pos(helper, 6, 1, 9 - i));
                if (type == EMERGENCY_BELL) health(s.lane, ally, 35 + i * 5);
                s.friends.add(ally);
                goals.add(new TowerAttackMonsterGoal(((EntityBackedTower) ally).runtimeEntity(s.lane).orElseThrow()));
            }
            s.start(15);
            if (type != EMERGENCY_BELL) {
                s.enemy(s.body.position().add(1, 0, -2), 50000, "ordinary");
                s.spawnEnemies(type == BARRIER_CORE ? 100 : 0, 1);
            }
            int ticks = type == PULSE_RELAY ? 104 : type == EMERGENCY_BELL ? 65 : 1;
            for (int tick = 1; tick <= ticks; tick++) {
                s.tower.tick(s.lane);
                goals.forEach(TowerAttackMonsterGoal::tick);
                if (type == BARRIER_CORE) {
                    var target = s.friends.getFirst();
                    double transfer = AugmentTowerService.redirectDamage(target, 100);
                    ((EntityBackedTower) target).runtimeEntity(s.lane).orElseThrow().applyTransferredDamage(transfer);
                }
                s.step();
            }
            return s.trace;
        }
    }

    private static List<Frame> offensive(GameTestHelper helper, TowerType type, int variant, boolean pack) {
        try (var s = new Scene(helper, type, pack)) {
            var tower = (OffensiveAugmentTower) s.tower;
            if (type == STARLIGHT_COCOON) {
                for (int r = 15 - variant; r < 15; r++) {
                    tower.markWaveStarted(r);
                    tower.onWaveStarted(s.lane, r);
                    tower.settleRound(s.lane, r, true);
                }
            }
            tower.beginPrepare(s.lane, 15);
            if (type == ORDNANCE_FACTORY) {
                var id = UUID.randomUUID();
                tower.onPaidSummon(id, variant == 2 ? Long.MAX_VALUE : 350);
                tower.onPaidSummon(id, 350);
            }
            s.start(15);
            var goal = new TowerAttackMonsterGoal(s.body);
            if (type == CAPACITOR_POST) {
                for (int step = 0; step < 120; step++) {
                    tower.tick(s.lane);
                    goal.tick();
                    s.step();
                }
            }
            var at = s.body.position();
            if (type == GIANT_HUNTER) {
                s.enemy(at.add(2.8, 0, 0), 30000, "too_close");
                s.enemy(at.add(4, 0, 0), 10000, variant == 0 ? "warden_boss_15" : "ordinary");
                var ignored = s.enemy(at.add(5, 0, 0), 15000, "proxy");
                ignored.runtimeMonster().setOrigin(kim.biryeong.semiontd.entity.monster.MonsterOrigin.BUILDER_PROXY);
                s.enemy(at.add(5, 0, 0), 10000, "equal");
            } else {
                var primary = s.enemy(at.add(4, 0, 0), 10000, "primary");
                if (type == ORDNANCE_FACTORY) {
                    for (int i = 1; i <= 9; i++) s.enemy(at.add(4, 0, .25 * i), 2000, "secondary-" + i);
                    OffensiveAugmentTowerGameTest.markLowPressure(s.enemies.get(variant == 1 ? 0 : 1).runtimeMonster());
                }
                if (type == CAPACITOR_POST) primary.runtimeMonster().grantShield(
                        kim.biryeong.semiontd.entity.monster.DamageType.MAGIC, 1000, 40,
                        helper.getLevel().getGameTime(), primary.runtimeMonster());
            }
            s.spawnEnemies(0, 0);
            if (type == CAPACITOR_POST && s.match != null) s.match.shield(1, 0, 1000);
            int ticks = type == CAPACITOR_POST ? 22 : type == GIANT_HUNTER ? 61 : 31;
            for (int tick = 1; tick <= ticks; tick++) {
                if (type == CAPACITOR_POST && tick == 2) {
                    s.enemies.getFirst().runtimeMonster().expireShields(helper.getLevel().getGameTime() + 40);
                    if (s.match != null) s.match.shield(1, 0, 0);
                }
                if (type == GIANT_HUNTER && tick == 4 && variant == 2) {
                    var to = at.add(2, 0, 0);
                    s.enemies.get(1).setPos(to);
                    if (s.match != null) s.match.relocate(2, to.x, to.y, to.z);
                }
                tower.tick(s.lane);
                goal.tick();
                s.step();
            }
            return s.trace;
        }
    }

    private static List<Frame> workshop(GameTestHelper helper, boolean pack) {
        try (var s = new Scene(helper, AMBUSH_WORKSHOP, pack)) {
            var points = AmbushMines.preview(s.lane, s.tower.position());
            if (points.size() != 3) throw new AssertionError("Missing ground");
            s.start(5);
            var weak = s.enemy(points.getFirst(), 1000, "low");
            OffensiveAugmentTowerGameTest.markLowPressure(weak.runtimeMonster());
            var strong = s.enemy(points.getFirst().add(.5, 0, 0), 1000, "strong");
            var flying = s.enemy(points.getFirst(), 1000, "airborne");
            var last = s.enemy(points.getLast(), 1000, "last");
            weak.setOnGround(true);
            flying.setNoGravity(true);
            strong.setOnGround(false);
            last.setOnGround(false);
            s.spawnEnemies(0, 0);
            for (int tick = 1; tick <= 12; tick++) {
                if (tick == 3) strong.setOnGround(true);
                if (tick == 8) {
                    var moved = points.get(1);
                    if (s.match != null) s.match.augmentGround(0, s.tower);
                    strong.setPos(moved);
                    strong.setOnGround(true);
                    last.setOnGround(true);
                    if (s.match != null) s.match.relocate(2, moved.x, moved.y, moved.z);
                }
                s.syncFlags();
                s.tower.tick(s.lane);
                s.step();
            }
            return s.trace;
        }
    }
}
