package kim.biryeong.semiontd.tower.ocean;

import static kim.biryeong.semiontd.tower.ocean.OceanTowers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;

public final class OceanParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private static final TowerDataKey<UUID> LOGICAL = TowerDataKey.of(
            Identifier.fromNamespaceAndPath("semiontd", "augment_logical_id"), UUID.class);
    private static final int[][] CELLS = {{3, 3}, {3, 4}, {2, 4}, {2, 3}, {3, 2}, {2, 2}};
    private static final List<List<TowerType>> TIERS = List.of(
            List.of(T1_PUFFERFISH, T1_SALMON, T1_COD, T1_TROPICAL_FISH, T1_SQUID, T1_WATER),
            List.of(T2_GUARDIAN, T2_LARGE_SALMON, T2_LARGE_COD, T2_LARGE_TROPICAL_FISH, T2_GLOW_SQUID, T2_SPRING_WATER),
            List.of(T3_ELDER_GUARDIAN, T3_GIANT_SALMON, T3_GIANT_COD, T3_GIANT_TROPICAL_FISH, T3_DOLPHIN, T3_CURRENT));

    private record Member(double hp, double water, long action, long dry, long transfer, double spent, long charges,
                          boolean tide, double power, double speed, int target) {}
    private record Frame(List<Member> board, List<Double> enemies) {}

    @GameTest(structure = ARENA)
    public void tankTransferHealingAndAllEighteenTowers(GameTestHelper helper) {
        for (var board : TIERS) {
            var frames = CombatReplay.compare(board.getFirst().id(), () -> run(helper, board, 125, true, 3,
                    new double[0]));
            var first = frames.getFirst().board();
            if (first.getFirst().transfer() == 0 || first.get(1).power() <= 0 || first.get(2).target() != 2
                    || first.get(4).action() <= 0 || first.get(5).action() <= 0) {
                throw new AssertionError("Missing water transfer, support, hunter, healing or supply " + first);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void chargesTideStartEndAndOpeningFloor(GameTestHelper helper) {
        var frames = CombatReplay.compare("ocean augments", () -> run(helper, TIERS.getLast(), 322, true, 3,
                new double[]{0, 1500, 80, 0, 2500}, "s", "g1", "g2", "p"));
        if (frames.get(238).board().getFirst().tide() || !frames.get(239).board().getFirst().tide()
                || !frames.get(318).board().getFirst().tide() || frames.get(319).board().getFirst().tide()
                || frames.get(239).board().getFirst().water() < 1500
                || frames.stream().noneMatch(f -> f.board().get(2).charges() > 0)) {
            throw new AssertionError("Missing tide boundaries or charges");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void currentCapsAtTwelveAndHitsStrongestIncomeTarget(GameTestHelper helper) {
        var frames = CombatReplay.compare("ocean current", () -> run(helper, List.of(T3_GIANT_COD), 150, false, 14,
                new double[]{1600}, "g2"));
        if (frames.getLast().enemies().equals(frames.getFirst().enemies())
                || frames.getLast().enemies().stream().filter(h -> h < 50000).count() != 11) {
            throw new AssertionError("Expected one income target and eleven nearby victims " + frames.getLast());
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void supplyDecayStopAndRecyclingBreaksTiesByLogicalId(GameTestHelper helper) {
        var board = List.of(T1_WATER, T2_SPRING_WATER, T3_CURRENT, T1_COD, T1_COD, T1_SALMON);
        var start = new double[]{0, 0, 0, 2500, 1750, 1400};
        var normal = CombatReplay.compare("ocean soft cap", () -> run(helper, board, 57, false, 3, start));
        var recycle = CombatReplay.compare("ocean recycling", () -> run(helper, board, 57, false, 3,
                new double[]{0, 0, 0, 2500, 100, 100}, "s"));
        if (normal.getFirst().board().get(3).water() != 2497
                || recycle.getFirst().board().get(4).water() <= 100) {
            throw new AssertionError("Missing stacked supply or stop threshold");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void dryAttackLastWaterAndDehydrationClock(GameTestHelper helper) {
        var frames = CombatReplay.compare("ocean dry", () -> run(helper,
                List.of(T1_COD, T1_SALMON, T2_LARGE_COD, T1_TROPICAL_FISH), 82, false, 3,
                new double[]{3, 1, 0, 0}, "g2"));
        if (frames.getFirst().board().getFirst().water() != 0 || frames.get(19).board().getFirst().dry() != 19
                || frames.get(20).board().getFirst().dry() != 0
                || frames.getLast().board().getFirst().hp() >= frames.getFirst().board().getFirst().hp()) {
            throw new AssertionError("Expected dehydration after the first attack");
        }
        helper.succeed();
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, int ticks, boolean counter,
                                   int count, double[] water, String... cards) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = UUID.randomUUID();
        var lane = OceanAugmentsGameTest.lane(helper, owner, cards);
        var towers = new ArrayList<EntityBackedTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int n = board.size();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var pos = OceanAugmentsGameTest.position(helper, CELLS[i][0], CELLS[i][1]);
                EntityBackedTower t = OceanTowers.isWaterTower(type) ? new OceanWaterTower(type, owner, TeamId.RED, 1, pos)
                        : new OceanTower(type, owner, TeamId.RED, 1, pos);
                lane.addTower(t);
                t.setData(LOGICAL, new UUID(27, i + 1));
                var a = t.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                towers.add(t);
                actors.add(a);
            }
            lane.assignAugmentSnapshot(lane.augmentSnapshot());
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                var a = actors.get(i);
                if (i < water.length && t instanceof OceanTower ocean) {
                    if (water[i] > ocean.water()) ocean.addWater(water[i] - ocean.water());
                    else ocean.spendWater(ocean.water() - water[i]);
                }
                if (counter && i == 0) {
                    t.syncHealth(t.currentMaxHealth() - 40);
                    a.setHealth((float) t.health());
                }
                if (match != null) {
                    match.oceanTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0, t.type().attackIntervalTicks(), 0,
                            a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(), t.type().damage(), t.type().range(),
                            0, 0, 0, t.aggroPriority()), t);
                }
            }
            towers.forEach(t -> t.onWaveStarted(lane, 1));
            var goals = actors.stream().map(TowerAttackMonsterGoal::new).toList();
            for (int j = 0; j < count; j++) {
                boolean income = j == count - 1;
                double hp = income ? 70000 : 50000;
                var pos = actors.getFirst().position().add(.6 + 1.5 * j / count, 0, .25);
                var e = OceanAugmentsGameTest.target(helper, lane, pos, 1, hp, income);
                var m = e.runtimeMonster();
                m.syncLaneProgress(.95 - .8 * j / count);
                enemies.add(e);
                if (match != null) {
                    boolean hits = counter && j == 0;
                    int slot = match.spawn(new CombatMatch.Unit(m.logicalId(), true, 1, 0, 20, 0,
                            pos.x, pos.y, pos.z, hp, hits ? 10 : 0, hits ? 4 : 0, 0,
                            m.armor(), m.resistance(), m.targetPriorityScore()),
                            CombatMatch.Skills.NONE);
                    if (hits) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                    if (income) match.villageEnemy(slot, true, false);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var t : towers) t.tick(lane);
                for (var t : towers) if (t.isDestroyed(lane)) t.notifyDeath(lane);
                for (int i = 0; i < n; i++) {
                    if (actors.get(i).isAlive() && towers.get(i) instanceof OceanTower) goals.get(i).tick();
                }
                if (counter && tick % 20 == 1) {
                    var a = actors.getFirst();
                    a.applyTransferredDamage(towers.getFirst().modifyIncomingDamage(a, a.damageSources().generic(), 10));
                }
                var members = new ArrayList<Member>();
                for (int i = 0; i < n; i++) {
                    var t = towers.get(i);
                    var a = actors.get(i);
                    var o = t instanceof OceanTower tower ? tower : null;
                    members.add(new Member(t.health(), o == null ? 0 : o.water(), t.cooldownTicksRemaining(),
                            o == null ? 0 : o.dehydrationTicks(), o == null ? 0 : o.transferCooldownTicks(),
                            o == null ? 0 : o.currentWaterSpent(), o == null ? 0 : o.currentCharges(),
                            o != null && o.tideActive(), a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                            enemies.indexOf(a.currentAttackTarget())));
                }
                var foes = enemies.stream().map(e -> e.runtimeMonster().health()).toList();
                frames.add(new Frame(members, foes));
                if (match != null) {
                    match.step();
                    for (int i = 0; i < n; i++) {
                        var out = match.state(i);
                        var s = out.ocean();
                        check(board.getFirst(), tick, i, members.get(i), new Member(out.health(), s.water(), s.action(),
                                s.dry(), s.transfer(), s.spent(), s.charges(), s.tide(), s.power(), s.speed(),
                                out.target() < 0 ? -1 : out.target() - n));
                    }
                    for (int j = 0; j < count; j++) {
                        check(board.getFirst(), tick, n + j, foes.get(j), match.state(n + j).health());
                    }
                }
                for (var a : actors) if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static void check(TowerType type, int tick, int slot, Object java, Object rust) {
        if (!java.equals(rust)) {
            throw new AssertionError(type.id() + " tick=" + tick + " slot=" + slot + " java=" + java + " rust=" + rust);
        }
    }
}
