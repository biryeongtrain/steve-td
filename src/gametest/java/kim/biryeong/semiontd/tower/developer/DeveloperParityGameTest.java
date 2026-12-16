package kim.biryeong.semiontd.tower.developer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class DeveloperParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private static final long ATTACK_SEED = 0x80610332_ffff1234L;
    private enum Case { BASE, JITTER, LONG, BURST, LOCK, COPIED, RESET, SURVIVE, GARBAGE, LAG, OFF, ZOMBIE }
    private record Frame(double hp, double max, int target, double range, int period, int priority,
                         DeveloperTower.Counters counters, List<Double> enemies) {}

    @GameTest(structure = ARENA)
    public void everyGrowthAndAbilityTower(GameTestHelper helper) {
        for (var type : DeveloperTowers.all()) {
            var trace = CombatReplay.compare(type.id(), () -> run(helper, type, Case.BASE, 41));
            boolean hit = trace.getLast().enemies().stream().anyMatch(h -> h < 10000);
            if (hit != DeveloperTowers.isGrowthTower(type)) {
                throw new AssertionError("Unexpected attack from " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void patchMilestonesDefectsAndOptimization(GameTestHelper helper) {
        for (var mode : List.of(Case.JITTER, Case.LONG, Case.LOCK, Case.COPIED, Case.BURST, Case.RESET)) {
            var trace = CombatReplay.compare(mode.name(), () -> run(helper, DeveloperTowers.BETA, mode, 225));
            if (trace.getLast().enemies().stream().allMatch(h -> h == 10000)) {
                throw new AssertionError("No attack " + mode);
            }
            if (mode == Case.BURST && trace.get(1).counters().action() != 5) {
                throw new AssertionError("Missing overkill pulse");
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void defenseStallsAndRecovery(GameTestHelper helper) {
        for (var mode : List.of(Case.SURVIVE, Case.GARBAGE, Case.LAG, Case.OFF, Case.ZOMBIE)) {
            var trace = CombatReplay.compare(mode.name(), () -> run(helper, DeveloperTowers.BETA, mode, 105));
            var first = trace.getFirst();
            var last = trace.getLast();
            boolean ok = switch (mode) {
                case SURVIVE -> first.counters().exception() > 0 && first.hp() < first.max();
                case GARBAGE -> first.counters().collected() > 0 && first.hp() == first.max()
                        && first.counters().defenseCount() == 2;
                case LAG -> first.range() == 0 && last.range() > 0;
                case OFF -> last.range() == 0;
                case ZOMBIE -> first.hp() == 0 && first.counters().zombie() == 100 && last.counters().zombie() == 0;
                default -> false;
            };
            if (!ok) throw new AssertionError("Missing condition " + mode + " first=" + first + " last=" + last);
        }
        helper.succeed();
    }

    private static void setup(DeveloperTower t, Case mode) {
        var bugs = switch (mode) {
            case JITTER -> List.of(DeveloperBug.FLOATING_POINT, DeveloperBug.FIRST_MISS, DeveloperBug.CACHE_MISS,
                    DeveloperBug.BUFFER_OVERRUN);
            case LONG -> List.of(DeveloperBug.LAZY_LOADING, DeveloperBug.HARDCODED, DeveloperBug.TIMEOUT, DeveloperBug.STEALTH);
            case LOCK -> List.of(DeveloperBug.INFINITE_LOOP, DeveloperBug.AGGRO_INVERSION, DeveloperBug.PRIMITIVE,
                    DeveloperBug.AGGRO_STORM);
            case BURST -> List.of(DeveloperBug.OVERKILL, DeveloperBug.MEMORY_LEAK);
            case RESET -> List.of(DeveloperBug.INTEGER_OVERFLOW, DeveloperBug.REVERSE_SORT, DeveloperBug.BOUNDARY);
            case SURVIVE -> List.of(DeveloperBug.SIGN_FLIP, DeveloperBug.EXCEPTION_HANDLING, DeveloperBug.STEALTH);
            case GARBAGE -> List.of(DeveloperBug.GARBAGE_COLLECTION);
            case ZOMBIE -> List.of(DeveloperBug.ZOMBIE_PROCESS);
            default -> List.<DeveloperBug>of();
        };
        for (var bug : bugs) {
            if (!DeveloperTowerData.addBug(t, bug)) throw new AssertionError("Could not add " + bug);
        }
        var opts = switch (mode) {
            case JITTER -> List.of(DeveloperOptimization.ACCURACY, DeveloperOptimization.RANGE);
            case RESET -> List.of(DeveloperOptimization.FIRE_RATE, DeveloperOptimization.DURABILITY);
            case LOCK -> List.of(DeveloperOptimization.ATTACK, DeveloperOptimization.SLOT);
            case BURST -> List.of(DeveloperOptimization.JUDGEMENT);
            default -> List.<DeveloperOptimization>of();
        };
        for (var opt : opts) DeveloperTowerData.addOptimization(t, opt);
        if (mode == Case.COPIED) {
            DeveloperTowerData.addCopiedBug(t, DeveloperBug.HARDCODED);
            DeveloperTowerData.addCopiedBug(t, DeveloperBug.LAZY_LOADING);
        }
        if (mode == Case.JITTER || mode == Case.RESET || mode == Case.LONG) {
            for (int i = 0; i < 3; i++) DeveloperTowerData.addPendingPatch(t, DeveloperPatch.ATTACK, .16);
            DeveloperTowerData.addPendingPatch(t, DeveloperPatch.FIRE_RATE, .12);
            DeveloperTowerData.addPendingPatch(t, DeveloperPatch.RANGE, .09);
        }
        if (mode == Case.SURVIVE || mode == Case.GARBAGE) {
            for (int i = 0; i < 2; i++) DeveloperTowerData.addPendingPatch(t, DeveloperPatch.HEALTH, .15);
            DeveloperTowerData.addPendingPatch(t, DeveloperPatch.AGGRO, 8.);
        }
        if (mode == Case.BURST) DeveloperTowerData.advanceLeak(t);
        if (mode == Case.LAG) DeveloperTowerData.addInstability(t, 5);
        if (mode == Case.OFF) DeveloperTowerData.scheduleMaintenance(t, 4);
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static List<Frame> run(GameTestHelper helper, TowerType base, Case mode, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int count = 6;
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(count + 1) : null) {
            var type = TowerBalanceRuntime.resolve(base);
            var pos = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 5)));
            var t = new DeveloperTower(type, owner, TeamId.RED, 1, pos);
            lane.addTower(t);
            if (mode == Case.COPIED || mode == Case.RESET) {
                lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(),
                        List.of(DeveloperAugments.COPIER, DeveloperAugments.INTENDED).stream().map(id ->
                                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, id,
                                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
            }
            setup(t, mode);
            t.resyncHealth(lane, true);
            t.useRandom(RandomSource.create(4096L));
            t.onWaveStarted(lane, 4);
            t.useRandom(RandomSource.create(ATTACK_SEED));
            var a = t.runtimeEntity(lane).orElseThrow();
            a.setNoAi(true);
            a.setNoGravity(true);
            if (match != null) match.developerTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0,
                    type.attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                    type.damage(), type.range(), 0, 0, 0, type.aggroPriority()), t, ATTACK_SEED);
            var goal = new TowerAttackMonsterGoal(a);
            int hit = mode == Case.SURVIVE ? 100 : mode == Case.GARBAGE || mode == Case.ZOMBIE ? 500 : 0;
            for (int j = 0; j < count; j++) {
                var at = a.position().add(.65 + j * .3, 0, 0);
                double hp = mode == Case.BURST && j == 0 ? 5 : mode == Case.LOCK ? 900 + 10 * j : 10000;
                var m = new Monster("build_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, j == 0 ? hit : 10, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.95 - .1 * j);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            hp, m.attackDamage(), 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (hit > 0 && j == 0) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            if (match != null) {
                var order = helper.getLevel().getEntities(a, a.getBoundingBox().inflate(20), enemies::contains);
                for (int j = 0; j < count; j++) {
                    var e = enemies.get(j);
                    match.developerEnemy(j + 1, e.runtimeMonster().id(), order.indexOf(e));
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                t.tick(lane);
                t.isDestroyed(lane);
                if (a.isAlive()) goal.tick();
                if (hit > 0 && tick == 1) {
                    var source = helper.getLevel().damageSources().mobAttack(enemies.getFirst());
                    a.hurtServer(helper.getLevel(), source, hit);
                    t.isDestroyed(lane);
                }
                var expected = new Frame(t.health(), t.currentMaxHealth(), !a.isAlive() ? -1 : enemies.indexOf(a.currentAttackTarget()),
                        a.attackRange(), a.attackIntervalTicks(), a.aggroPriority(), t.combatCounters(),
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList());
                frames.add(expected);
                if (match != null) {
                    match.step();
                    var out = match.state(0);
                    var s = out.developer();
                    int target = out.health() <= 0 || out.target() < 0 || match.state(out.target()).health() <= 0
                            ? -1 : out.target() - 1;
                    var hp = new ArrayList<Double>();
                    for (int j = 1; j <= count; j++) hp.add(match.state(j).health());
                    var counters = new DeveloperTower.Counters(s.ticks(), s.stall(), s.offline(), s.cache(), s.quiet(),
                            s.overkill(), s.action(), s.candidates(), s.exception(), s.collected(), s.zombie(),
                            s.locks(), s.attackCount(), s.defenseCount(), s.attack(), s.health());
                    var actual = new Frame(out.health(), out.effectiveMaxHealth(), target, s.range(),
                            (int) s.interval(), (int) s.priority(), counters, hp);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(type.id() + " " + mode + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    }
                }
                if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            DeveloperStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }
}
