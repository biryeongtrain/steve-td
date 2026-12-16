package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.undead.LegacyRecipientTower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class AdvancedParityGameTest {
    private record Frame(double health, double maximum, double range, int interval, double enemy, boolean targeted) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void advancedAnimalsAndUndeadAttackOnSameTicks(GameTestHelper helper) {
        verifyRoster(helper, false);
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void lastSurvivorsRetainCappedStacksAndApplyLeaderEffectsOnce(GameTestHelper helper) {
        verifyRoster(helper, true);
    }

    private static void verifyRoster(GameTestHelper helper, boolean losses) {
        var previous = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            int count = 0;
            for (var role : AdvTowers.values()) {
                if (role.family() != AdvTowers.Family.ANIMAL
                        && (losses || role.family() != AdvTowers.Family.UNDEAD)) continue;
                var reference = CombatRuntime.javaReference(() -> duel(helper, role, losses));
                if (reference.getLast().enemy() >= 5000 || !reference.getLast().targeted()) {
                    throw new AssertionError(role + " never engaged");
                }
                if (CombatRuntime.enabled() && !reference.equals(duel(helper, role, losses))) {
                    throw new AssertionError(role + " Java reference changed");
                }
                count++;
            }
            if (count != (losses ? 16 : 26)) throw new AssertionError("Incomplete ADV roster " + count);
        } finally {
            TowerBalanceRuntime.apply(previous);
        }
        helper.succeed();
    }

    private static List<Frame> duel(GameTestHelper helper, AdvTowers role, boolean losses) {
        int n = losses ? role.tier() + 1 : 1;
        var trace = new ArrayList<Frame>();
        try (var arena = new Arena(helper, losses ? 7802 : 7801, n)) {
            var tower = arena.add(role, 0);
            var sibling = role;
            while (sibling.previous() != null) sibling = sibling.previous();
            for (int i = 1; i < n; i++) arena.add(sibling, i);
            arena.start(n - 1);
            var source = tower.runtimeEntity(arena.lane).orElseThrow();
            var goal = new TowerAttackMonsterGoal(source);
            var match = arena.match;
            int cooldown = 0;
            for (int tick = 1; tick <= n + 40; tick++) {
                boolean sacrifice = tick < n;
                if (sacrifice) {
                    arena.kill(tick);
                } else {
                    if (tick == n && match != null) match.sleep(n, 60);
                    tower.tick(arena.lane);
                    goal.tick();
                }
                var frame = new Frame(tower.health(), tower.currentMaxHealth(), tower.adjustAttackRange(tower.type().range()),
                        source.attackIntervalTicks(), arena.enemy.runtimeMonster().health(), source.currentAttackTarget() == arena.enemy);
                trace.add(frame);
                if (match == null) continue;
                match.step();
                var output = match.state(0);
                var actual = new Frame(output.health(), output.effectiveMaxHealth(),
                        role.family() == AdvTowers.Family.ANIMAL ? output.packRange() : tower.type().range(),
                        role.family() == AdvTowers.Family.ANIMAL ? (int) output.packInterval() : tower.type().attackIntervalTicks(),
                        match.state(n).health(), output.target() == n);
                if (!frame.equals(actual)) {
                    throw new AssertionError(role + " tick=" + tick + " java=" + frame + " rust=" + actual);
                }
                if (!sacrifice) {
                    cooldown = cooldown <= 1 ? frame.interval() : cooldown - 1;
                    if (output.cooldownTicks() != cooldown) throw new AssertionError(role + " cooldown at " + tick);
                }
                if (losses) {
                    int remaining = Math.max(0, n - 1 - tick);
                    int limit = Math.min(role.tier(), TowerBalanceRuntime.abilityInt(role.type().id(), "maxStacks"));
                    int stacks = Math.min(limit, tick);
                    boolean last = remaining == 0;
                    boolean full = last && role.tier() >= 3 && stacks == limit;
                    if (output.packRemaining() != remaining || output.packStacks() != stacks
                            || output.packPower() != (last && !full ? 2 * stacks : stacks)
                            || output.lastSurvivor() != last || output.packLeader() != (full && role.tier() == 4)) {
                        throw new AssertionError(role + " incorrect pack at " + tick);
                    }
                }
            }
        }
        return trace;
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void twoGiftsFollowDistanceOrderAndKeepSeparateFlatUnits(GameTestHelper helper) {
        var previous = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var reference = CombatRuntime.javaReference(() -> gifts(helper));
            if (CombatRuntime.enabled() && !reference.equals(gifts(helper))) {
                throw new AssertionError("Legacy reference changed");
            }
        } finally {
            TowerBalanceRuntime.apply(previous);
        }
        helper.succeed();
    }

    private static List<LegacyRecipientTower.Snapshot> gifts(GameTestHelper helper) {
        var trace = new ArrayList<LegacyRecipientTower.Snapshot>();
        try (var arena = new Arena(helper, 7803, 7)) {
            arena.add(AdvTowers.T3_MELEE_TOWER, 0);
            arena.add(AdvTowers.T3_RANGED_SKELETON_TOWER, 4);
            arena.add(AdvTowers.T2_ZOMBIE_TOWER, 1);
            arena.add(AdvTowers.T3_ZOMBIE_TOWER, -1);
            arena.add(AdvTowers.T2_UNDEAD_ANIMAL_TOWER, 3);
            arena.add(AdvTowers.T1_ZOMBIE_TOWER, 5);
            arena.add(AdvTowers.T1_UNDEAD_ANIMAL_TOWER, 2);
            arena.start(60);
            for (int donor = 0; donor < 2; donor++) {
                arena.kill(donor);
                if (arena.match != null) arena.match.step();
                int recipients = 0;
                for (int i = 0; i < arena.board.size(); i++) {
                    var tower = arena.board.get(i);
                    var saved = LegacyRecipientTower.snapshot(tower);
                    if (saved.received()) recipients++;
                    trace.add(saved);
                    if (arena.match == null) continue;
                    var out = arena.match.state(i);
                    var actual = new LegacyRecipientTower.Snapshot(out.legacyAttack(), out.legacyHealth(), out.horseAttack(),
                            out.drownedHealth(), out.legacyReceived(), out.legacyGiven());
                    if (!saved.equals(actual) || tower.health() != out.health() || tower.currentMaxHealth() != out.effectiveMaxHealth()) {
                        throw new AssertionError(tower.type().id() + " donor=" + donor + " java=" + saved + " hp=" + tower.health()
                                + " rust=" + actual + " hp=" + out.health());
                    }
                }
                if (recipients != 2 * (donor + 1)) throw new AssertionError("Expected two new recipients per donor");
            }
            if (trace.get(2).drowned() <= 0 || trace.get(2).health() <= 0 || trace.get(3).drowned() <= 0
                    || trace.get(11).horse() <= 0 || trace.get(12).attack() <= 0 || trace.getLast().received()) {
                throw new AssertionError("Incorrect grant or recipient " + trace);
            }
        }
        return trace;
    }

    private static final class Arena implements AutoCloseable {
        private final PlayerLane lane;
        private final CombatMatch match;
        private final BlockPos pos;
        private final List<EntityBackedTower> board = new ArrayList<>();
        private final SemionMonsterEntity enemy;
        private final int id;

        Arena(GameTestHelper helper, int id, int size) {
            this.id = id;
            pos = helper.absolutePos(new BlockPos(10, 2, 11));
            var center = Vec3.atCenterOf(pos);
            var layout = new LaneRegionLayout(id, center.add(8, 0, 0), List.of(center), center.add(-7, 0, 0),
                    BlockBounds.of(pos.offset(-9, -2, -9), pos.offset(10, 6, 9)), List.of(GridPosition.from(pos)));
            lane = new PlayerLane(TeamId.RED, id, UUID.randomUUID(), helper.getLevel(), layout);
            enemy = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
            var monster = new Monster("adv", TeamId.RED, id, Optional.empty(), Optional.empty(),
                    5000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
            enemy.configureFrom(monster, layout);
            enemy.setNoAi(true);
            enemy.setPos(center.add(1.25, .5, 0));
            if (!helper.getLevel().addFreshEntity(enemy)) throw new AssertionError("ADV target missing");
            monster.markMinecraftEntitySpawned(enemy.getId(), enemy.getX(), enemy.getY(), enemy.getZ());
            lane.activeMonsters().add(monster);
            match = CombatRuntime.enabled() ? CombatRuntime.match(size + 1) : null;
            AreaEffectLaneIndex.register(lane);
        }

        EntityBackedTower add(AdvTowers role, int offset) {
            var actor = (EntityBackedTower) ProductionTowerCatalog.find(role.type().id()).orElseThrow().create(
                    lane.ownerPlayer(), TeamId.RED, id, GridPosition.from(pos.offset(0, 0, offset)));
            board.add(actor);
            lane.addTower(actor);
            return actor;
        }

        void start(int dormant) {
            lane.markWaveStarted(1);
            for (var tower : board) {
                var source = tower.runtimeEntity(lane).orElseThrow();
                source.setNoAi(true);
                if (match == null) continue;
                var type = tower.type();
                int slot = AdvancedCombat.spawn(match, new CombatMatch.Unit(source.getUUID(), false, id, 0,
                        type.attackIntervalTicks(), 0, source.getX(), source.getY(), source.getZ(), type.maxHealth(),
                        type.damage(), type.range(), source.chaseSpeedModifier(), 0, 0, tower.aggroPriority()), tower);
                match.sleep(slot, slot == 0 ? dormant : 60);
            }
            if (match != null) {
                match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, id, 0, 1, 0, enemy.getX(), enemy.getY(), enemy.getZ(),
                        5000, 10000, 12, 0, 0, 0, enemy.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
            }
        }

        void kill(int slot) {
            if (!lane.killTower(board.get(slot))) throw new AssertionError("Death not processed at " + slot);
            if (match != null) match.forcedTarget(board.size(), slot);
        }

        @Override
        public void close() {
            if (match != null) match.close();
            enemy.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
