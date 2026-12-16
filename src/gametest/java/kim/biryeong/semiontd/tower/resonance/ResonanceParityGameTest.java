package kim.biryeong.semiontd.tower.resonance;

import static kim.biryeong.semiontd.tower.resonance.ResonanceTowers.*;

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
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class ResonanceParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private static final TowerDataKey<UUID> LOGICAL = TowerDataKey.of(
            Identifier.fromNamespaceAndPath("semiontd", "augment_logical_id"), UUID.class);
    private static final int[][] CELLS = {{0, 0}, {-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
    private static final List<TowerType> ALL = List.of(FOCUS_CRYSTAL, FOCUS_PRISM, FOCUS_CORE,
            WAVE_CRYSTAL, WAVE_PRISM, WAVE_CORE, FROST_CRYSTAL, FROST_PRISM, FROST_CORE,
            AMPLIFY_CRYSTAL, AMPLIFY_PRISM, AMPLIFY_CORE);

    private record Member(double health, double max, long level, long links, long friend, double speed,
                          double aura, long pulse, long harmony, long cycle, long interval, double protect, int target) {}
    private record Enemy(double health, double movement, double attack) {}
    private record Frame(List<Member> members, List<Enemy> foes) {}

    @GameTest(structure = ARENA)
    public void allTiersAndBranchesWithFiveAdjacentLinks(GameTestHelper helper) {
        for (int i = 0; i < ALL.size(); i++) {
            TowerType type = ALL.get(i);
            var support = ResonanceTowers.aspectOf(type) == ResonanceAspect.FOCUS ? WAVE_CRYSTAL : FOCUS_CRYSTAL;
            var board = List.of(type, support, support, support, support, support);
            var frames = CombatReplay.compare(type.id(), () -> run(helper, board, 53, false, false));
            var first = frames.getFirst().members().getFirst();
            if (first.level() != 1 + i % 3 || first.links() != 5 || first.target() != 0) {
                throw new AssertionError("Unexpected tower or link setup " + first);
            }
            if (frames.getLast().foes().getFirst().health() >= 50000) throw new AssertionError("Missing attack");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void auraHarmonyProtectionAndCycleOrder(GameTestHelper helper) {
        var board = List.of(FROST_CORE, FOCUS_CORE, WAVE_CORE, AMPLIFY_CORE, FOCUS_PRISM, WAVE_PRISM, AMPLIFY_PRISM);
        var frames = CombatReplay.compare("resonance cards", () -> run(helper, board, 124, true, false));
        var first = frames.getFirst().members();
        if (first.get(1).aura() <= 0 || first.getFirst().speed() <= 0 || first.getFirst().max() != 157.5
                || frames.get(118).members().getFirst().cycle() != 0
                || frames.get(119).members().stream().anyMatch(m -> m.cycle() != 1)
                || frames.stream().noneMatch(f -> f.members().getFirst().protect() > 0)) {
            throw new AssertionError("Expected the amplified board and cycle at tick 120");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void internetFriendLinksOnceAndKeepsWaveSnapshot(GameTestHelper helper) {
        var board = List.of(WAVE_CORE, FROST_CORE, AMPLIFY_CORE, WAVE_CRYSTAL, FOCUS_PRISM);
        var frames = CombatReplay.compare("remote friend", () -> run(helper, board, 31, true, true));
        var linked = frames.getFirst().members().getLast();
        if (linked.friend() != 1 || linked.links() != 1 || frames.getLast().members().getLast().friend() != 1
                || frames.getLast().members().get(1).health() != 0) {
            throw new AssertionError("Unexpected friend " + linked);
        }
        helper.succeed();
    }

    private static PlayerLane lane(GameTestHelper helper) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, new UUID(263, 25), helper.getLevel(), layout);
    }

    private static AugmentSnapshot cards() {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of(ResonanceTower.FRIEND, ResonanceTower.REMOTE,
                ResonanceTower.HARMONY, ResonanceTower.CYCLE).stream().map(card -> new PlayerAugmentState.Selection(
                        5, AugmentRarity.GOLD, card, PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, int ticks, boolean cards, boolean isolated) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        var lane = lane(helper);
        AreaEffectLaneIndex.register(lane);
        var towers = new ArrayList<ResonanceTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int n = board.size();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 3) : null) {
            for (int i = 0; i < n; i++) {
                int[] cell = isolated && i == n - 1 ? new int[] {-5, 0} : CELLS[i];
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(6 + cell[0], 2, 6 + cell[1])));
                var t = new ResonanceTower(TowerBalanceRuntime.resolve(board.get(i)),
                        lane.ownerPlayer(), lane.teamId(), lane.laneId(), grid, grid);
                lane.addTower(t);
                t.setData(LOGICAL, new UUID(25, i + 1));
                var actor = t.runtimeEntity(lane).orElseThrow();
                actor.setNoAi(true);
                actor.setNoGravity(true);
                towers.add(t);
                actors.add(actor);
            }
            if (cards) lane.assignAugmentSnapshot(cards());
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                var a = actors.get(i);
                var type = t.type();
                t.syncHealth(t.maxHealth() * .625);
                a.setHealth((float) t.health());
                if (match != null) {
                    match.resonanceTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0, type.attackIntervalTicks(), 0,
                            a.getX(), a.getY(), a.getZ(), t.maxHealth(), type.damage(), type.range(),
                            0, 0, 0, t.aggroPriority()), t);
                }
            }
            ResonanceService.captureWaveStart(lane);
            long start = helper.getLevel().getGameTime();
            var goals = actors.stream().map(TowerAttackMonsterGoal::new).toList();
            for (int j = 0; j < 3; j++) {
                var pos = actors.getFirst().position().add(1.5 + .875 * j, 0, 0);
                var monster = new Monster("resonance_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        50000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(monster, lane.laneLayout());
                e.setNoAi(true);
                e.setNoGravity(true);
                e.setPos(pos);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Unable to spawn monster");
                monster.markMinecraftEntitySpawned(e.getId(), pos.x, pos.y, pos.z);
                monster.syncLaneProgress(.95 - .15 * j);
                lane.activeMonsters().add(monster);
                enemies.add(e);
                if (match != null) {
                    boolean hits = j == 0 && (isolated || towers.getFirst().aspect() == ResonanceAspect.AMPLIFY);
                    int slot = match.spawn(new CombatMatch.Unit(monster.logicalId(), true, 1, 0, 20, 0,
                            pos.x, pos.y, pos.z, 50000, hits ? (isolated ? 5000 : 8) : 0, hits ? 12 : 0,
                            0, 0, 0, monster.targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (hits) {
                        match.forcedTarget(slot, isolated ? 1 : 0);
                        if (isolated) match.sleep(slot, 5);
                    } else match.sleep(slot, 500);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                if (cards) ResonanceService.tickAugments(lane, start + tick);
                for (var t : towers) if (t.isDestroyed(lane)) t.notifyDeath(lane);
                for (int i = 0; i < n; i++) if (actors.get(i).isAlive()) goals.get(i).tick();
                if (isolated && tick == 6) actors.get(1).applyTransferredDamage(5000);
                if (towers.getFirst().aspect() == ResonanceAspect.AMPLIFY && tick % 20 == 1) {
                    var a = actors.getFirst();
                    double hit = 8 * (1 - a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION));
                    a.applyTransferredDamage(towers.getFirst().modifyIncomingDamage(a, a.damageSources().generic(), hit));
                }
                var members = new ArrayList<Member>();
                var foes = new ArrayList<Enemy>();
                for (int i = 0; i < n; i++) {
                    var t = towers.get(i);
                    var a = actors.get(i);
                    long friend = towers.stream().filter(other -> other.logicalId().equals(t.internetFriend()))
                            .mapToInt(towers::indexOf).findFirst().orElse(-1);
                    members.add(new Member(t.health(), t.currentMaxHealth(), t.resonanceLevel(), t.resonanceLinks(),
                            friend, t.auraAttackSpeedBonus(), t.auraDamageVsSlowedBonus(), t.pulseCharge(), t.harmonyCharge(),
                            t.lastCycle(), a.attackIntervalTicks(), a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                            enemies.indexOf(a.currentAttackTarget())));
                }
                for (var e : enemies) {
                    foes.add(new Enemy(e.runtimeMonster().health(),
                            e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                            e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION)));
                }
                frames.add(new Frame(members, foes));
                if (match != null) {
                    match.step();
                    for (int i = 0; i < n; i++) {
                        var out = match.state(i);
                        var s = out.resonance();
                        var actual = new Member(out.health(), out.effectiveMaxHealth(), s.level(), s.links(), s.friend(),
                                s.auraSpeed(), s.auraDamage(), s.pulse(), s.harmony(), s.cycle(), s.period(), s.protect(),
                                out.target() < 0 ? -1 : out.target() - n);
                        check(board.getFirst(), tick, i, members.get(i), actual);
                    }
                    for (int j = 0; j < enemies.size(); j++) {
                        var out = match.state(n + j);
                        check(board.getFirst(), tick, j, foes.get(j), new Enemy(out.health(), out.slow(), out.resonance().fatigue()));
                    }
                }
                for (var actor : actors) if (actor.isAlive()) actor.aiStep();
                for (var enemy : enemies) if (enemy.isAlive()) enemy.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static void check(TowerType type, int tick, int index, Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(type.id() + " tick=" + tick + " slot=" + index + " java=" + expected + " rust=" + actual);
        }
    }
}
