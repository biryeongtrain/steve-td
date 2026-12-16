package kim.biryeong.semiontd.tower.insect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.InsectCombat;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

import static kim.biryeong.semiontd.tower.insect.InsectGameTest.*;

public final class InsectParityGameTest {
    private record Frame(int deaths, int revivals, int delay, double maximum, double hp, double close,
                         double boundary, double outside, double anchor) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void insectsAndMoltingInsectsExplodeAndReviveAtTheSameTime(GameTestHelper helper) {
        var old = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            int checked = 0;
            for (var role : InsectTowers.all()) {
                if (InsectTowers.isSpawner(role)) continue;
                for (var type : List.of(role, AdvTowers.forRole(role))) {
                    var trace = CombatReplay.compare(type.id(), () -> replay(helper, type, false));
                    if (trace.getFirst().delay() <= 0 || trace.getFirst().close() >= 5000
                            || trace.getFirst().boundary() >= 5000 || trace.getFirst().outside() != 5000
                            || trace.getLast().revivals() != 1 || trace.getLast().hp() <= 0) {
                        throw new AssertionError("Incomplete hatch trace " + type.id());
                    }
                    checked++;
                }
            }
            if (checked != 18) throw new AssertionError("Missing insect units " + checked);
        } finally {
            TowerBalanceRuntime.apply(old);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void modifiedFreshBonusAndRevivalDelayUseRuntimeConfiguration(GameTestHelper helper) {
        var old = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            var abilities = new LinkedHashMap<>(defaults.abilities());
            var custom = new LinkedHashMap<>(abilities.get(InsectBalance.GLOBAL_ID));
            custom.put("freshPowerMultiplier", 1.75);
            custom.put("reviveBaseTicks", 80.);
            abilities.put(InsectBalance.GLOBAL_ID, custom);
            TowerBalanceRuntime.apply(new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), abilities));
            var type = InsectTowers.SILVERFISH;
            var trace = CombatReplay.compare("insect settings", () -> replay(helper, type, false));
            if (trace.getFirst().delay() != 80 || trace.getFirst().maximum() != type.maxHealth() * 1.75) {
                throw new AssertionError("Inactive runtime settings " + trace.getFirst());
            }
            var accelerated = CombatReplay.compare("hatch", () -> replay(helper, type, true));
            if (accelerated.getFirst().delay() != 40 || accelerated.getLast().hp() != accelerated.getLast().maximum()) {
                throw new AssertionError("Incorrect hatch timing or shell");
            }
        } finally {
            TowerBalanceRuntime.apply(old);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void equalPriorityBeesPickTheSameMonsterWithoutForcedContact(GameTestHelper helper) {
        var previous = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (int run = 0; run < 16; run++) verifyBeeTarget(helper);
        } finally {
            TowerBalanceRuntime.apply(previous);
        }
        helper.succeed();
    }

    private static void verifyBeeTarget(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        var a = floor(helper, 5, 2, 5);
        var enemies = new ArrayList<SemionMonsterEntity>();
        AreaEffectLaneIndex.register(lane);
        prepareFloor(helper, a);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(5) : null) {
            var bee = new InsectUnitTower(InsectTowers.BEE, owner, TeamId.RED, 1, a, a);
            lane.addTower(bee);
            lane.markWaveStarted(1);
            var source = towerEntity(helper, bee);
            source.setNoAi(true);
            if (match != null) InsectCombat.spawn(match, base(lane, bee), bee);
            for (double x : new double[]{1.6, 2, 2.01, 2.6}) {
                var enemy = spawnTarget(helper, lane, source.position().add(x, 0, 0), 5000, 0, 1);
                enemies.add(enemy);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, 1, 0, 1, 0,
                            enemy.getX(), enemy.getY(), enemy.getZ(), 5000, 0, 0, 0, 100, 0,
                            enemy.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.sleep(slot, 5);
                }
            }
            var origin = source.position();
            record Move(int target, net.minecraft.world.phys.Vec3 position) {}
            var first = CombatReplay.compare("bee UUID priority", () -> {
                // Movement is immediate. Rewind the reference pass before replaying the very same tick.
                source.setPos(origin);
                source.recordCurrentAttackTarget(null);
                new TowerAttackMonsterGoal(source).tick();
                return new Move(enemies.indexOf(source.currentAttackTarget()), source.position());
            });
            int selected = first.target();
            require(selected >= 0 && selected < 3 && source.isAlive(), "Unexpected bee selection=" + selected
                    + " living=" + source.isAlive() + " range=" + source.attackRange() + " id=" + source.getUUID()
                    + " candidates=" + enemies.stream().map(e -> e.getUUID() + "/" + source.distanceToSqr(e)
                            + "/" + e.runtimeMonster().targetPriorityScore() + "/" + source.isValidAttackTarget(e)).toList());
            if (match != null) {
                match.step();
                var actual = match.state(0);
                require(actual.target() == 1 + selected && actual.insectDeaths() == 0,
                        "Unforced bee selection differs at " + selected);
                require(actual.x() == first.position().x() && actual.y() == first.position().y() && actual.z() == first.position().z(),
                        "Movement mismatch " + first.position() + " versus " + actual.x() + "," + actual.y() + "," + actual.z());
            }
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            InsectAugments.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void originalBeesReserveLarvaeOnceAndLarvaeDoNotReproduce(GameTestHelper helper) {
        var previous = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            CombatReplay.compare("colony and larva", () -> brood(helper));
        } finally {
            TowerBalanceRuntime.apply(previous);
        }
        helper.succeed();
    }

    private static List<Double> brood(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        lane.assignAugmentSnapshot(augmentSnapshot(InsectAugments.MARCH, InsectAugments.COLONY,
                InsectAugments.EVOLUTION_I, InsectAugments.EVOLUTION_II));
        var a = floor(helper, 5, 2, 5);
        var b = floor(helper, 3, 2, 5);
        var parent = new InsectUnitTower(InsectTowers.BEE, owner, TeamId.RED, 1, a, a);
        var sibling = new InsectUnitTower(InsectTowers.SILVERFISH, owner, TeamId.RED, 1, b, b);
        SemionMonsterEntity target = null;
        AreaEffectLaneIndex.register(lane);
        prepareFloor(helper, a, b);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(11) : null) {
            parent.recordPlacementEconomy(30, 1);
            lane.addTower(parent);
            lane.addTower(sibling);
            lane.markWaveStarted(1);
            var source = towerEntity(helper, parent);
            target = spawnTarget(helper, lane, source.position().add(1, 0, 0), 5000, 0, 1);
            if (match != null) {
                InsectCombat.spawn(match, base(lane, parent), parent);
                InsectCombat.spawn(match, base(lane, sibling), sibling);
                match.sleep(1, 20);
                for (int i = 0; i < 8; i++) {
                    InsectCombat.reserveLarva(match, new CombatMatch.Unit(UUID.randomUUID(), false, 1, 0, 1, 0,
                            source.getX(), source.getY(), source.getZ(), 1, 0, 0, 0, 0, 0, 0), parent);
                }
                int enemy = match.spawn(new CombatMatch.Unit(target.getUUID(), true, 1, 0, 1, 0,
                        target.getX(), target.getY(), target.getZ(), 5000, 0, 0, 0, 100, 0, 0), CombatMatch.Skills.NONE);
                match.sleep(enemy, 20);
            }
            parent.detonateOnContact(source, target);
            InsectAugments.flush(lane);
            var children = lane.towers().stream().filter(InsectUnitTower.class::isInstance)
                    .map(InsectUnitTower.class::cast).filter(InsectUnitTower::isLarva).toList();
            require(children.size() == 2 && parent.reviveTicksRemaining() > 0, "Missing larvae or original anchor");
            double first = target.runtimeMonster().health();
            if (match != null) {
                match.step();
                require(match.state(0).insectSpawned() == 2 && match.state(0).revivalTicks() == parent.reviveTicksRemaining(),
                        "Incorrect egg count or colony link");
                require(match.state(10).health() == first, "Incorrect parent detonation");
                for (int i = 0; i < 8; i++) {
                    var out = match.state(2 + i);
                    double expected = i < 2 ? children.get(i).currentMaxHealth() : 0;
                    require(out.health() == expected, "Larval health includes evolution more than once");
                }
            }
            for (var child : children) child.detonateOnContact(towerEntity(helper, child), target);
            InsectAugments.flush(lane);
            double second = target.runtimeMonster().health();
            require(second < first && InsectAugments.activeLarvae(lane) == 0, "Children must explode without reproducing");
            if (match != null) {
                match.step();
                require(match.state(10).health() == second, "Incorrect child detonation");
                for (int i = 2; i < 4; i++) {
                    var out = match.state(i);
                    require(out.insectLarva() && out.insectExplosions() == 1 && out.insectSpawned() == 0
                            && out.health() == 0 && out.revivalTicks() == 0, "Larva revived or reproduced");
                }
            }
            return List.of(first, second, children.getFirst().currentMaxHealth());
        } finally {
            if (target != null) target.discard();
            lane.clearTowers();
            InsectAugments.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    private static List<Frame> replay(GameTestHelper helper, TowerType type, boolean accelerated) {
        var owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        if (accelerated) lane.assignAugmentSnapshot(augmentSnapshot(InsectAugments.SHELL, InsectAugments.HATCH));
        var a = floor(helper, 5, 2, 5);
        var b = floor(helper, 3, 2, 5);
        var spawner = AdvTowers.belongsTo(type, AdvTowers.Family.INSECT) ? AdvTowers.SPAWNER.type() : InsectTowers.SPAWNER;
        var unit = new InsectUnitTower(type, owner, TeamId.RED, 1, a, a);
        var anchor = new InsectSpawnerTower(spawner, owner, TeamId.RED, 1, b, b);
        var targets = new ArrayList<SemionMonsterEntity>();
        var trace = new ArrayList<Frame>();
        AreaEffectLaneIndex.register(lane);
        prepareFloor(helper, a, b);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(5) : null) {
            unit.recordPlacementEconomy(30, 1);
            lane.addTower(anchor);
            lane.addTower(unit);
            lane.markWaveStarted(1);
            var source = towerEntity(helper, unit);
            source.setNoAi(true);
            var center = source.position();
            double radius = InsectBalance.deathExplosionRadius(type);
            targets.add(spawnTarget(helper, lane, center.add(1, 0, 0), 5000, 0, 1));
            targets.add(spawnTarget(helper, lane, center.add(0, 0, radius), 5000, 100, 1));
            targets.add(spawnTarget(helper, lane, center.add(radius + .01, 0, 0), 5000, 0, 1));
            boolean contact = unit.usesContactDetonation();
            if (match != null) {
                InsectCombat.spawn(match, base(lane, anchor), anchor);
                InsectCombat.spawn(match, base(lane, unit), unit);
                if (!contact) match.sleep(1, 1);
                for (int i = 0; i < targets.size(); i++) {
                    var enemy = targets.get(i);
                    int slot = match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, 1, 0, 1, 0,
                            enemy.getX(), enemy.getY(), enemy.getZ(), 5000, i == 0 ? 10000 : 0,
                            5, 0, 100, i == 1 ? 100 : 0, enemy.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (i == 0) match.forcedTarget(slot, 1);
                    if (contact || i > 0) match.sleep(slot, 500);
                }
            }
            if (contact) {
                // Match the initial target across runs even when multiple equal-priority monsters are in reach.
                source.recordCurrentAttackTarget(targets.getFirst());
                if (match != null) match.forcedTarget(1, 2);
                new TowerAttackMonsterGoal(source).tick();
            } else {
                source.setHealth(0);
            }
            require(!unit.isDestroyed(lane) && unit.reviveTicksRemaining() > 0, "Expected linked death " + type.id()
                    + " target=" + targets.indexOf(source.currentAttackTarget()) + " health=" + source.getHealth()
                    + " delay=" + unit.reviveTicksRemaining());
            int delay = unit.reviveTicksRemaining();
            for (int elapsed = 0; elapsed <= delay; elapsed++) {
                if (elapsed > 0) unit.tick(lane);
                boolean alive = elapsed == delay;
                if (alive && accelerated) {
                    require(unit.modifyIncomingDamage(null, null, 10000) == 0, "Shell should block the revived hit");
                }
                var frame = new Frame(unit.deathsThisRound(), alive ? 1 : 0, Math.max(0, unit.reviveTicksRemaining()),
                        unit.currentMaxHealth(), alive ? unit.health() : 0, targets.get(0).runtimeMonster().health(),
                        targets.get(1).runtimeMonster().health(), targets.get(2).runtimeMonster().health(), anchor.health());
                trace.add(frame);
                if (match == null) continue;
                if (elapsed == 1 && !contact) match.sleep(2, accelerated ? delay - 1 : delay);
                if (alive) match.sleep(1, 1);
                match.step();
                var state = match.state(1);
                var actual = new Frame((int) state.insectDeaths(), (int) state.insectRevivals(), (int) state.revivalTicks(),
                        state.effectiveMaxHealth(), state.health(), match.state(2).health(), match.state(3).health(),
                        match.state(4).health(), match.state(0).health());
                if (!frame.equals(actual) || state.insectExplosions() != 1 || state.insectShell()) {
                    throw new AssertionError(type.id() + " tick=" + elapsed + " java=" + frame + " rust=" + actual);
                }
            }
        } finally {
            targets.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            InsectAugments.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
        }
        return trace;
    }

    private static CombatMatch.Unit base(PlayerLane lane, EntityBackedTower tower) {
        var source = tower.runtimeEntity(lane).orElseThrow();
        var type = tower.type();
        return new CombatMatch.Unit(source.getUUID(), false, 1, 0, type.attackIntervalTicks(), 0,
                source.getX(), source.getY(), source.getZ(), type.maxHealth(), type.damage(), type.range(),
                source.chaseSpeedModifier(), 0, 0, tower.aggroPriority());
    }
}
