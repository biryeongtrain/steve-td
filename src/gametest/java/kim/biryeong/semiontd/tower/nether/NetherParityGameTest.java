package kim.biryeong.semiontd.tower.nether;

import static kim.biryeong.semiontd.tower.nether.NetherTowers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class NetherParityGameTest {
    private enum Scenario { BASE, CARDS, LETHAL, OVERKILL, DECAY }

    private record Frame(double health, NetherTower.Progress progress, List<Double> enemies) {}

    private static final List<TowerType> ALL = List.of(T1_STRIDER, T2_PIGLIN, T3_PIGLIN_BRUTE,
            T1_HOGLIN, T2_ZOGLIN, T3_ZOMBIFIED_PIGLIN, T1_MAGMA_CUBE, T2_BLAZE, T3_GHAST,
            T1_SKELETON, T2_WITHER_SKELETON, T3_WITHER);

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void everyNetherTowerWithCriticalHealthAndIncome(GameTestHelper helper) {
        for (var type : ALL) {
            var frames = CombatReplay.compare(type.id(), () -> run(helper, type, .29, 87, Scenario.BASE));
            if (frames.getLast().progress().attacks() < 2 || !frames.getFirst().progress().critical()) {
                throw new AssertionError("Expected critical attack and follow-up for " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void naturalTransitionAllCardsAndPhaseExpiration(GameTestHelper helper) {
        for (var type : ALL) {
            var frames = CombatReplay.compare(type.id() + " cards", () -> run(helper, type, .001, 90, Scenario.CARDS));
            if (!frames.getFirst().progress().zombie() || frames.getFirst().progress().phase() != 59
                    || frames.get(59).progress().phase() != 0) {
                throw new AssertionError("Transition timing changed for " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void lethalDamageProtectionDeathAndOneTotem(GameTestHelper helper) {
        var frames = CombatReplay.compare("nether incoming", () -> run(helper, T1_HOGLIN, .33, 82, Scenario.LETHAL));
        if (frames.getFirst().progress().phase() != 60 || frames.get(20).health() != 1
                || frames.get(60).progress().revival() != 20 || !frames.get(80).progress().revived()
                || frames.get(81).health() != 0 || frames.get(81).progress().revival() != 0) {
            throw new AssertionError("Unexpected totem or phase timing");
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void criticalOverkillAndPiglinKillBonus(GameTestHelper helper) {
        for (var type : List.of(T2_PIGLIN, T3_PIGLIN_BRUTE, T1_SKELETON, T2_WITHER_SKELETON)) {
            var frames = CombatReplay.compare(type.id() + " kill",
                    () -> run(helper, type, .22, 88, Scenario.OVERKILL));
            if (frames.getFirst().enemies().getFirst() != 0 || !frames.getFirst().progress().critical()) {
                throw new AssertionError("Missing critical kill " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void decayDeathHoldsLaneUntilTotemAndPreservesBloodCharges(GameTestHelper helper) {
        var frames = CombatReplay.compare("nether decay",
                () -> run(helper, T1_STRIDER, .001, 135, Scenario.DECAY));
        var last = frames.getLast().progress();
        if (!last.revived() || last.charges() != 5 || last.attacks() != 0) {
            throw new AssertionError("Unexpected natural death or blood amount " + last);
        }
        helper.succeed();
    }

    private static Frame snapshot(CombatMatch match, int count) {
        var state = match.state(0);
        var s = state.nether();
        var progress = new NetherTower.Progress(s.zombie(), s.attacks(), s.reduced(), s.pulse(), s.marks(),
                s.critical(), s.loss(), s.charges(), s.phase(), s.used(), s.revived(), state.revivalTicks());
        var hp = new ArrayList<Double>();
        for (int i = 1; i <= count; i++) hp.add(match.state(i).health());
        return new Frame(state.health(), progress, hp);
    }

    private static List<Frame> run(GameTestHelper helper, TowerType base, double ratio,
                                    int ticks, Scenario scenario) {
        boolean lethal = scenario == Scenario.LETHAL;
        boolean augmented = scenario == Scenario.CARDS || lethal;
        var previous = TowerBalanceRuntime.current();
        var lane = NetherAugmentsGameTest.lane(helper, new UUID(263, 24));
        var type = TowerBalanceRuntime.resolve(base);
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int count = isSkeletonLine(type) && !type.id().equals(T3_WITHER.id()) ? 1 : 3;
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(1 + count) : null) {
            var tower = new NetherTower(type, lane.ownerPlayer(), TeamId.RED, 1,
                    GridPosition.from(helper.absolutePos(new BlockPos(3, 2, 4))));
            lane.addTower(tower);
            if (augmented) NetherAugmentsGameTest.select(tower, NetherTower.BLOODLETTING,
                    NetherTower.HOT_BLOODED, NetherTower.SECOND_PHASE, NetherTower.TOTEM);
            if (scenario == Scenario.DECAY) {
                NetherAugmentsGameTest.select(tower, NetherTower.BLOODLETTING, NetherTower.TOTEM);
            }
            var source = tower.runtimeEntity(lane).orElseThrow();
            source.setNoAi(true);
            source.setNoGravity(true);
            tower.syncHealth(tower.currentMaxHealth() * ratio);
            source.setHealth((float) tower.health());
            var goal = new TowerAttackMonsterGoal(source);
            if (match != null) {
                match.netherTower(new CombatMatch.Unit(source.getUUID(), false, 1, 0, type.attackIntervalTicks(), 0,
                        source.getX(), source.getY(), source.getZ(), tower.currentMaxHealth(), type.damage(),
                        type.range(), 0, 0, 0, tower.aggroPriority()), tower);
                if (scenario == Scenario.DECAY) match.sleep(0, 500);
            }
            for (int n = 0; n < count; n++) {
                double hp = n == 0 ? (scenario == Scenario.OVERKILL ? 2 : 20000) : n == 1 ? 12000 : 8000;
                var enemy = NetherAugmentsGameTest.target(helper, lane, source.position().add(1 + n * .5, 0, 0), hp, n == 0);
                enemies.add(enemy);
                enemy.runtimeMonster().syncLaneProgress(n == 0 ? .95 : .5 / n);
                if (match != null) {
                    boolean attacker = lethal && n == 0;
                    int slot = match.spawn(new CombatMatch.Unit(enemy.runtimeMonster().logicalId(), true, 1, 0, 20, 0,
                            enemy.getX(), enemy.getY(), enemy.getZ(), hp, attacker ? 5000 : 0, attacker ? 4 : 0,
                            0, 0, 0, enemy.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.villageEnemy(slot, n == 0, false);
                    if (attacker) match.forcedTarget(slot, 0);
                    else match.sleep(slot, 500);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                tower.tick(lane);
                // PlayerLane.tick prunes the previous entity tick's dead monsters after tickTowers().
                lane.activeMonsters().removeIf(enemy -> enemy.health() <= 0);
                if (tower.isDestroyed(lane)) {
                    tower.notifyDeath(lane);
                } else {
                    var current = tower.runtimeEntity(lane).orElseThrow();
                    if (current != source) {
                        source = current;
                        source.setNoAi(true);
                        source.setNoGravity(true);
                        goal = new TowerAttackMonsterGoal(source);
                    }
                    if (scenario != Scenario.DECAY) goal.tick();
                    if (lethal && tick % 20 == 1) {
                        source.applyTransferredDamage(5000);
                        if (tower.health() == 0) tower.notifyDeath(lane);
                    }
                }
                var frame = new Frame(tower.health(), tower.progress(),
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList());
                frames.add(frame);
                if (match != null) {
                    match.step();
                    var actual = snapshot(match, count);
                    if (!frame.equals(actual)) {
                        throw new AssertionError(type.id() + " tick=" + tick + " java=" + frame + " rust=" + actual);
                    }
                }
                if (source.isAlive()) source.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(previous);
        }
    }
}
