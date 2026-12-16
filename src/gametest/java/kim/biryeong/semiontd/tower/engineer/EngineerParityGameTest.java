package kim.biryeong.semiontd.tower.engineer;

import static kim.biryeong.semiontd.tower.engineer.EngineerTowers.*;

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
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class EngineerParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private record Foe(double hp, boolean taunted, double slow, double x, double y, double z) {}
    private record Frame(double hp, long active, boolean armed, long path, long cooldown, long fuse, long pending,
                         long repeat, boolean used, long plate, List<Foe> enemies) {}
    private record Walk(double x, double z, int chosen, int pressed, int total) {}

    @GameTest(structure = ARENA)
    public void allTrapTiersWithPhysicalSignal(GameTestHelper helper) {
        for (var kind : TrapKind.values()) {
            for (int tier = 1; tier <= 3; tier++) {
                int level = tier;
                var frames = CombatReplay.compare(kind + " " + tier,
                        () -> run(helper, kind, level, null, false, 127));
                var first = frames.getFirst();
                if (first.path() != 1 || first.active() == 0 || frames.getLast().active() != 0) {
                    throw new AssertionError("Wrong active duration " + kind + first);
                }
                if (kind == TrapKind.DOOR && (!first.enemies().getFirst().taunted()
                        || frames.getLast().enemies().getFirst().taunted())) throw new AssertionError("Missing taunt");
                if (kind == TrapKind.SLIME && first.enemies().getFirst().slow() == 0) throw new AssertionError("Missing slow");
                if (kind == TrapKind.TNT && frames.get(59).enemies().getFirst().hp() == 50000) {
                    throw new AssertionError("Missing blast");
                }
                if (kind == TrapKind.PISTON && (first.enemies().getFirst().x() == first.enemies().get(1).x()
                        || first.enemies().get(1).x() != laneStartX(helper))) {
                    throw new AssertionError("Missing displacement");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void dispenserPiercesAndReacquires(GameTestHelper helper) {
        var trace = CombatReplay.compare("pierce", () -> run(helper, TrapKind.DISPENSER, 3, null, true, 135));
        var first = trace.getFirst();
        if (first.pending() != 2 || first.enemies().get(1).hp() >= 50000
                || first.enemies().get(2).hp() != 50000 || trace.get(4).enemies().get(1).hp() >= first.enemies().get(1).hp()) {
            throw new AssertionError("Missing burst " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void delayedBlastUsesOriginalCenter(GameTestHelper helper) {
        var frames = CombatReplay.compare("TNT", () -> run(helper, TrapKind.TNT, 2, null, true, 186));
        if (frames.get(59).repeat() != 40 || frames.get(99).repeat() != 0 || !frames.getLast().used()
                || frames.get(99).enemies().getFirst().hp() >= frames.get(98).enemies().getFirst().hp()) {
            throw new AssertionError("Missing delayed explosion");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void directedRepeatersAndDisconnectedPlates(GameTestHelper helper) {
        for (var dir : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            var frames = CombatReplay.compare("wire " + dir,
                    () -> run(helper, TrapKind.DISPENSER, 2, dir, true, 125));
            var last = frames.getLast();
            if (dir == Direction.EAST ? last.path() != 3 || last.active() == 0 : last.active() != 0) {
                throw new AssertionError("Wrong directed signal " + dir + " " + last);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void golemPriorityAndCooldown(GameTestHelper helper) {
        var trace = CombatReplay.compare("golem", () -> walk(helper));
        if (trace.getFirst().chosen() != 5 || trace.getLast().pressed() != 4) {
            throw new AssertionError("Unexpected route " + trace.getFirst() + " " + trace.getLast());
        }
        helper.succeed();
    }

    private static double laneStartX(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(1, 2, 1)).getX() + .5;
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static AugmentSnapshot cards() {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "g2", "p").stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_engineer_towers_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static Tower install(GameTestHelper helper, PlayerLane lane, TowerType template, int x, int z) {
        var type = TowerBalanceRuntime.resolve(template);
        var floor = helper.absolutePos(new BlockPos(x, 2, z));
        var pos = GridPosition.from(floor);
        helper.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        helper.getLevel().setBlock(floor.above(), Blocks.AIR.defaultBlockState(), 3);
        var tower = ProductionTowerCatalog.entry(type).orElseThrow().factory()
                .create(type, lane.ownerPlayer(), lane.teamId(), 1, pos, pos);
        lane.addTower(tower);
        return tower;
    }

    private static void register(CombatMatch match, PlayerLane lane) {
        int id = 0;
        for (var t : lane.towers()) {
            var pos = t.originalPosition();
            var at = new Vec3(pos.x() + .5, pos.y() + 1, pos.z() + .5);
            double h = 1;
            if (t instanceof EngineerTrapTower trap) {
                var a = trap.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                at = a.position();
                h = a.getBbHeight();
            }
            if (t instanceof EngineerCircuitTower c && c.plateKind() != null) at = at.add(0, .0625, 0);
            if (match == null) continue;
            match.engineerTower(new CombatMatch.Unit(new UUID(0, ++id), false, 1, 0, 20, 0,
                    at.x, at.y, at.z, t.currentMaxHealth(), 0, 0, 0, 0, 0, t.aggroPriority()), t, h);
        }
    }

    private static List<Walk> walk(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        var trace = new ArrayList<Walk>();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(5) : null) {
            var golem = (EngineerGolemTower) install(helper, lane, COPPER_GOLEM, 4, 6);
            int x = 5;
            for (var kind : PlateKind.values()) install(helper, lane, plate(kind), x++, 6);
            register(match, lane);
            lane.markWaveStarted(1);
            var actor = golem.golemEntity(lane);
            for (int tick = 1; tick <= 73; tick++) {
                golem.tick(lane);
                var next = golem.targetPlate();
                int chosen = next == null ? 0 : lane.towers().indexOf(lane.towerAt(next)) + 1;
                var expected = new Walk(actor.getX(), actor.getZ(), chosen, golem.pressesThisWave(),
                        EngineerPressStates.count(owner));
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var out = match.state(0);
                    var s = out.engineer();
                    var actual = new Walk(out.x(), out.z(), (int) s.chosen(), (int) s.presses(), (int) s.total());
                    if (!expected.equals(actual)) {
                        throw new AssertionError("golem tick " + tick + " java=" + expected + " rust=" + actual);
                    }
                }
            }
            return trace;
        } finally {
            lane.clearTowers();
            EngineerPressStates.clear(owner);
        }
    }

    private static List<Frame> run(GameTestHelper helper, TrapKind kind, int tier, Direction direction,
                                   boolean augmented, int ticks) {
        var owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        var trace = new ArrayList<Frame>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        int n = direction == null ? 2 : 4;
        int count = 4;
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < 37; i++) EngineerPressStates.recordPress(owner);
            var trap = (EngineerTrapTower) install(helper, lane, trap(kind, tier), 6, 6);
            var plate = (EngineerCircuitTower) install(helper, lane, plate(PlateKind.GOLD), direction == null ? 5 : 3, 6);
            if (direction != null) {
                install(helper, lane, REDSTONE_DUST, 4, 6);
                install(helper, lane, repeater(direction), 5, 6);
            }
            if (augmented) lane.assignAugmentSnapshot(cards());
            lane.markWaveStarted(5);
            var actor = trap.runtimeEntity(lane).orElseThrow();
            register(match, lane);
            for (int j = 0; j < count; j++) {
                double distance = kind == TrapKind.DISPENSER ? 2 + j * 1.5 : 1 + j * .75;
                var at = actor.position().add(0, 0, distance);
                var m = new Monster("engineer_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        50000, 0, 20, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.95 - j * .12);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            50000, 20, 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.engineerEnemy(slot, m.laneProgress(), e.getBbWidth(), e.getBbHeight());
                    match.finalDefense(slot, m.inFinalDefenseCombat());
                    if (kind != TrapKind.DOOR || j != 0) match.sleep(slot, ticks + 1);
                }
            }
            if (direction == null) {
                if (!plate.pressPlate(lane)) throw new AssertionError("Press failed");
                if (match != null) match.engineerPress(1, 0, 10);
            }
            var signal = trap.originalPosition();
            var pos = new BlockPos(signal.x(), signal.y() + 1, signal.z());
            for (int tick = 1; tick <= ticks; tick++) {
                long now = helper.getLevel().getGameTime() + tick - 1;
                if (tick == 2 && augmented && direction == null && kind == TrapKind.DISPENSER) {
                    var at = actor.position().add(12, 0, 0);
                    enemies.getFirst().setPos(at);
                    if (match != null) match.relocate(n, at.x, at.y, at.z);
                }
                if (match != null) {
                    match.engineerClock(0, tick - 1);
                    match.engineerSignal(0, helper.getLevel().hasNeighborSignal(pos));
                }
                trap.replayTick(lane, now);
                if (kind == TrapKind.DOOR && tick == 1) {
                    actor.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(enemies.getFirst()), 20);
                }
                var t = trap.timing(now);
                var expected = new Frame(trap.health(), trap.activeTicksRemaining(), trap.armed(),
                        trap.activationPlateDistance(), t.cooldown(), t.fuse(), t.pending(), t.repeat(), t.used(), t.plate(),
                        enemies.stream().map(e -> new Foe(e.runtimeMonster().health(), e.getTarget() == actor,
                                e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                                e.getX(), e.getY(), e.getZ())).toList());
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var out = match.state(0);
                    var s = out.engineer();
                    var foes = new ArrayList<Foe>();
                    for (int i = n; i < n + count; i++) {
                        var e = match.state(i);
                        foes.add(new Foe(e.health(), e.engineer().forced() == 1, e.engineer().slow(), e.x(), e.y(), e.z()));
                    }
                    var actual = new Frame(out.health(), s.active(), s.armed() != 0, s.distance(), s.cooldown(),
                            s.fuse(), s.queue(), s.delay(), s.used() != 0, s.plate(), foes);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(kind + " " + tier + " " + direction + " tick=" + tick
                                + " java=" + expected + " rust=" + actual);
                    }
                }
                for (var e : enemies) e.aiStep();
            }
            return trace;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            EngineerPressStates.clear(owner);
        }
    }
}
