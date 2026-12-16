package kim.biryeong.semiontd.tower.ancientcity;

import static kim.biryeong.semiontd.tower.ancientcity.AncientCityAugmentsGameTest.*;
import static kim.biryeong.semiontd.tower.ancientcity.AncientCityTowers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.TowerType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public final class AncientCityParityGameTest {
    private record Caster(double hp, long cooldown, long retaliation, boolean active, double resonance, long territory) {}
    private record Enemy(double health, double mark, double slow) {}
    private record Frame(List<Caster> towers, List<Enemy> enemies) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void allThirteenTiersUseCurrentAndMissingHealthAtTheCast(GameTestHelper helper) {
        for (var type : AncientCityTowers.all()) {
            var frames = CombatReplay.compare(type.id(), () -> simulate(helper, List.of(type), false, 66));
            var start = frames.getFirst();
            var last = frames.getLast();
            var role = AncientCityTowers.roleOf(type);
            if (last.enemies().getFirst().health() >= start.enemies().getFirst().health()
                    || last.enemies().getLast().health() != 8000
                    || role == AncientCityRole.SENSOR && start.enemies().getFirst().mark() <= 0
                    || role == AncientCityRole.SHRIEKER && start.enemies().getFirst().slow() <= 0
                    || role == AncientCityRole.CATALYST && start.towers().getFirst().retaliation() <= 0) {
                throw new AssertionError("Missing effect for " + type.id() + " " + last);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void sharedMarksAndTheStrongestWardenFireOnlyOnOccupiedCells(GameTestHelper helper) {
        var types = List.of(SENSOR_T2, SENSOR_T3, WARDEN_T1, WARDEN_T4, SHRIEKER_T2);
        var frames = CombatReplay.compare("city cards", () -> simulate(helper, types, false, 68, "s", "g1", "g2", "p"));
        if (frames.getFirst().enemies().stream().filter(e -> e.mark() > 0).count() != 3
                || frames.getFirst().enemies().getLast().health() != 8000) {
            throw new AssertionError("Missing shared detection or foreign lane hit " + frames.getFirst());
        }
        var far = CombatReplay.compare("city range", () -> simulate(helper, List.of(WARDEN_T1), true, 3, "g1"));
        if (far.getFirst().enemies().getFirst().health() >= 20000) throw new AssertionError("No remote damage");
        var normal = CombatReplay.compare("city default", () -> simulate(helper, List.of(WARDEN_T1), true, 3));
        if (normal.getFirst().enemies().getFirst().health() != 20000) throw new AssertionError("Overextended range");
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void simultaneousKillsRespectLaneOrderEligibleFloorAndGrowthCap(GameTestHelper helper) {
        var result = CombatReplay.compare("city growth", () -> grow(helper));
        if (result.size() != 19) throw new AssertionError("Expected 9 seeded + 4 wave start + 6 kills " + result);
        helper.succeed();
    }

    private static List<Integer> grow(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        var lane = lane(helper, UUID.randomUUID(), "g2");
        var enemies = new ArrayList<SemionMonsterEntity>();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            // A non-colliding column is ineligible even if a kill falls directly above it.
            helper.getLevel().setBlock(helper.absolutePos(new BlockPos(0, 3, 0)), Blocks.WATER.defaultBlockState(), 2);
            var towers = new ArrayList<AncientCityTower>();
            towers.add(tower(helper, lane, WARDEN_T4, 3, 3));
            for (int x = 0; x <= 6; x++) {
                for (int z = 0; z <= 6; z++) {
                    if (x != 3 || z != 3) towers.add(tower(helper, lane, CATALYST_T1, x, z));
                }
            }
            lane.markWaveStarted(1);
            if (AncientCityStates.territoryCount(lane.ownerPlayer()) != 13) throw new AssertionError("Wrong seed");
            // Floor cells have a separate budget even when the entire arena contains only one actor.
            if (CombatRuntime.enabled()) {
                try (var single = CombatRuntime.match(1)) {
                    var t = towers.getFirst();
                    if (AncientCityWave.floor(t, lane).size() <= 32) throw new AssertionError("Need a large floor");
                    spawn(single, helper, lane, t);
                    for (int i = 0; i < 20; i++) single.ready(0);
                    try {
                        single.ready(0);
                        throw new AssertionError("Floor capacity leaked into regular controls");
                    } catch (IllegalStateException expected) {
                        if (!expected.getMessage().contains("Too many combat controls")) throw expected;
                    }
                    single.step();
                    for (int i = 0; i < 32; i++) single.ready(0);
                    single.step();
                    if (single.state(0).city().territory() != 13) throw new AssertionError("Lost terrain during transfer");
                }
            }
            // Death order is deliberately different from descending max health.
            for (int[] coord : new int[][]{{0,0},{6,6},{3,3},{0,6},{2,3},{5,6},{3,2},{6,0},{0,1}}) {
                enemies.add(target(helper, lane, coord[0], coord[1], 1, 10 + enemies.size(), false));
            }
            try (var match = CombatRuntime.enabled() ? CombatRuntime.match(towers.size() + enemies.size()) : null) {
                if (match != null) {
                    for (var t : towers) {
                        int i = spawn(match, helper, lane, t);
                        if (i > 0) match.sleep(i, 1);
                    }
                    for (var e : enemies) enemy(match, e, 1, 0, enemies.indexOf(e));
                }
                towers.getFirst().tick(lane);
                for (var e : enemies) {
                    if (e.runtimeMonster().health() > 0) throw new AssertionError("Missed attributed death");
                    AncientCityStates.recordAttributedDeath(lane.ownerPlayer(), lane, 1, e.position());
                }
                if (match != null) match.step();
                var cells = new ArrayList<Integer>();
                for (int i = 0; i < towers.size(); i++) {
                    boolean active = AncientCityStates.resonanceActive(towers.get(i));
                    if (active) cells.add(i);
                    if (match != null) {
                        var state = match.state(i).city();
                        if (state.territory() != 19 || state.growth() != 6 || state.active() != active) {
                            throw new AssertionError("Sculk cell " + i + " java=" + active + " rust=" + state);
                        }
                    }
                }
                return cells;
            }
        } finally {
            cleanup(lane, enemies);
            TowerBalanceRuntime.apply(original);
        }
    }

    private static int spawn(CombatMatch match, GameTestHelper helper, PlayerLane lane, AncientCityTower tower) {
        var e = entity(helper, tower);
        var type = tower.type();
        return match.cityTower(new CombatMatch.Unit(e.getUUID(), false, 1, 1, type.attackIntervalTicks(), 0,
                e.getX(), e.getY(), e.getZ(), tower.currentMaxHealth(), type.damage(), type.range(), 0, 0, 0,
                tower.aggroPriority()), tower, lane);
    }

    private static int enemy(CombatMatch match, SemionMonsterEntity target, int laneId, double hit, int order) {
        var runtime = target.runtimeMonster();
        int slot = match.spawn(new CombatMatch.Unit(target.getUUID(), true, laneId, 0, 20, 1,
                target.getX(), target.getY(), target.getZ(), runtime.maxHealth(), hit, hit > 0 ? 3 : 0,
                0, 1, 0, runtime.targetPriorityScore()), CombatMatch.Skills.NONE);
        match.cityEnemy(slot, runtime.senderTeam().isPresent(), order, true);
        if (hit > 0) match.forcedTarget(slot, 0);
        return slot;
    }

    private static List<Frame> simulate(GameTestHelper helper, List<TowerType> types, boolean far, int ticks, String... cards) {
        var original = TowerBalanceRuntime.current();
        var lane = lane(helper, UUID.randomUUID(), cards);
        var targets = new ArrayList<SemionMonsterEntity>();
        var towers = new ArrayList<AncientCityTower>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var frames = new ArrayList<Frame>();
        try {
            for (var type : types) {
                int i = towers.size();
                var t = tower(helper, lane, type, far ? 0 : 3 - i % 3, far ? 0 : 3 - i / 3);
                towers.add(t);
                goals.add(new TowerAttackMonsterGoal(entity(helper, t)));
            }
            lane.markWaveStarted(1);
            targets.add(target(helper, lane, far ? 6 : 4, far ? 6 : 3, 1, 20000, true));
            if (!far) {
                targets.add(target(helper, lane, 4, 4, 1, 18000, false));
                targets.add(target(helper, lane, 5, 3, 1, 14000, false));
            }
            targets.add(target(helper, lane, 3, 4, 2, 8000, false));
            int n = towers.size();
            boolean catalyst = towers.getFirst().role() == AncientCityRole.CATALYST;
            var scaling = MonsterScalingConfig.defaultConfig();
            try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + targets.size()) : null) {
                if (match != null) for (var t : towers) spawn(match, helper, lane, t);
                for (var e : targets) {
                    e.runtimeMonster().syncLaneProgress(e == targets.getFirst() ? .75 : .25);
                    int order = (int) targets.stream().filter(x ->
                            x.runtimeMonster().logicalId().compareTo(e.runtimeMonster().logicalId()) < 0).count();
                    if (match != null) enemy(match, e, e == targets.getLast() ? 2 : 1,
                            e == targets.getFirst() && catalyst ? 10 : 0, order);
                }
                for (int tick = 1; tick <= ticks; tick++) {
                    for (var t : towers) t.tick(lane);
                    for (var t : towers) if (t.isDestroyed(lane)) throw new AssertionError("Unexpected death");
                    for (var goal : goals) goal.tick();
                    if (catalyst && tick % 20 == 1) {
                        var t = towers.getFirst();
                        var e = entity(helper, t);
                        e.applyTransferredDamage(t.modifyIncomingDamage(e, e.damageSources().generic(), 10));
                    }
                    var expected = new Frame(towers.stream().map(t -> new Caster(t.health(), t.cooldownTicksRemaining(),
                            t.retaliationTicksRemaining(), AncientCityStates.resonanceActive(t), AncientCityStates.resonanceBonus(t),
                            AncientCityStates.territoryCount(lane.ownerPlayer()))).toList(),
                            targets.stream().map(e -> new Enemy(e.runtimeMonster().health(),
                                    AncientCityMarks.damageBonus(e.runtimeMonster(), lane.ownerPlayer()),
                                    e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION))).toList());
                    frames.add(expected);
                    if (match != null) {
                        match.step();
                        var actors = new ArrayList<Caster>();
                        var victims = new ArrayList<Enemy>();
                        for (int i = 0; i < n; i++) {
                            var out = match.state(i);
                            var city = out.city();
                            actors.add(new Caster(out.health(), city.cooldown(), city.retaliation(), city.active(),
                                    city.resonance(), city.territory()));
                            if (cards.length == 4 && city.pulses() != (types.get(i) == WARDEN_T4 ? 1 : 0)) {
                                throw new AssertionError("Incorrect shared pulse " + i + " " + city);
                            }
                        }
                        for (int i = 0; i < targets.size(); i++) {
                            var out = match.state(n + i);
                            victims.add(new Enemy(out.health(), out.city().mark(), out.slow()));
                        }
                        var actual = new Frame(actors, victims);
                        if (!actual.equals(expected)) throw new AssertionError(types.getFirst().id()
                                + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    }
                    for (var target : targets) {
                        target.runtimeMonster().tickSurvivalScaling(scaling, tick);
                        target.aiStep();
                    }
                }
            }
            return frames;
        } finally {
            cleanup(lane, targets);
            TowerBalanceRuntime.apply(original);
        }
    }
}
