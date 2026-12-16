package kim.biryeong.semiontd.tower.plant;

import static kim.biryeong.semiontd.tower.plant.PlantTowers.*;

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
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class PlantParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { SEED, FLOWER, MEADOW, MINE, GARDENER, PANDA, TREE }
    private record Member(double hp, double max, long waitTicks, double power, double reach, long period,
                          double healthShare, double powerShare, double regen, double x, double z, boolean dash) {}
    private record Enemy(double hp, double slow, double fatigue, double weak, double frail, double rangeLoss,
                         boolean charmed) {}
    private record Frame(List<Member> members, List<Enemy> enemies) {}

    @GameTest(structure = ARENA)
    public void allTwelveSoilDevices(GameTestHelper helper) {
        for (var type : TERRAFORM_TOWERS) {
            var frames = check(helper, Mode.SEED, List.of(type), 2);
            var e = frames.getFirst().enemies().getFirst();
            if (soilOf(type) == PlantSoil.DESERT && e.hp() >= 50000
                    || soilOf(type) == PlantSoil.MYCELIUM && e.frail() <= 0) {
                throw new AssertionError("Missing field effect " + e);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void meadowNovaAndPodzolCriticalHits(GameTestHelper helper) {
        for (var type : COMBAT_TOWERS) {
            if (soilOf(type) == PlantSoil.MYCELIUM || soilOf(type) == PlantSoil.DESERT) continue;
            var last = check(helper, Mode.FLOWER, List.of(type), 80).getLast();
            if (last.enemies().getFirst().hp() >= 50000) throw new AssertionError("No primary damage " + type.id());
            if (type == T3_PODZOL_PITCHER_TOWER && last.enemies().get(1).hp() >= 60000) {
                throw new AssertionError("Missing splash");
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void thornReflectionAndSandAura(GameTestHelper helper) {
        for (var type : COMBAT_TOWERS) {
            if (soilOf(type) != PlantSoil.DESERT) continue;
            var first = check(helper, Mode.FLOWER, List.of(type), 3).getFirst();
            if (first.enemies().getFirst().hp() >= 50000 || first.enemies().getFirst().fatigue() != .25 * TowerBalanceRuntime.ability(type.id(), "soilPower", 1)) {
                throw new AssertionError("Missing reflection " + first);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void allMineFusesAndDisables(GameTestHelper helper) {
        for (var type : COMBAT_TOWERS) {
            if (soilOf(type) != PlantSoil.MYCELIUM) continue;
            var frames = check(helper, Mode.MINE, List.of(type), 25);
            if (frames.getFirst().enemies().getFirst().hp() != 50000
                    || frames.getLast().enemies().getFirst().weak() != 1.0
                    || frames.getLast().enemies().getFirst().hp() >= 50000) throw new AssertionError("Missing spore");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void healOverlapAndPartyGrowth(GameTestHelper helper) {
        var frames = check(helper, Mode.MEADOW, List.of(T3_MEADOW_TOWER, T2_MEADOW_TOWER, T1_MEADOW_NOVA_TOWER), 23);
        var first = frames.getFirst().members().getLast();
        if (first.healthShare() <= 0 || first.hp() <= 21) throw new AssertionError("Missing shared growth");
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void gardenerHealDominateDrainAndPiercingLine(GameTestHelper helper) {
        var first = check(helper, Mode.GARDENER, List.of(GARDENER_TOWER, T2_MEADOW_TOWER), 4).getFirst();
        if (!first.enemies().get(1).charmed() || first.members().getLast().regen() <= 0
                || first.enemies().get(2).hp() >= 50000) throw new AssertionError("Missing gardener action " + first);
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void pandaChargesAtAllRanks(GameTestHelper helper) {
        for (var type : PANDA_TOWERS) {
            var trace = check(helper, Mode.PANDA, List.of(type), 35);
            if (!trace.getFirst().members().getFirst().dash() || trace.getLast().members().getFirst().dash()
                    || trace.getFirst().enemies().getFirst().rangeLoss() <= 0) throw new AssertionError("Missing roll");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void worldTreeGrowthAndRoots(GameTestHelper helper) {
        var frames = check(helper, Mode.TREE, List.of(T2_OAK_SEED_TOWER, T3_PODZOL_LILAC_TOWER), 19);
        var first = frames.getFirst().members().getLast();
        if (first.powerShare() <= 0 || first.max() <= 300) throw new AssertionError("Missing world tree effect " + first);
        helper.succeed();
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }


    private static List<Frame> check(GameTestHelper helper, Mode mode, List<TowerType> board, int ticks) {
        return CombatReplay.compare(board.toString(), () -> run(helper, mode, board, ticks));
    }

    private static List<Frame> run(GameTestHelper helper, Mode mode, List<TowerType> board, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        var owner = new UUID(37, 1);
        var lane = lane(helper, owner);
        var actors = new ArrayList<SemionTowerEntity>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var trace = new ArrayList<Frame>();
        int n = board.size();
        int count = 3;
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int x = 0; x <= 14; x++) for (int z = 0; z <= 14; z++) helper.setBlock(x, 1, z, Blocks.STONE);
            var site = GridPosition.from(helper.absolutePos(new BlockPos(4, 1, 6)));
            var soil = soilOf(board.getFirst());
            if (soil != null && mode != Mode.SEED && mode != Mode.TREE) {
                PlantSoilStates.terraform(lane, owner, site, 3, soil);
            }
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(4, 1, 6 + i)));
                var t = (EntityBackedTower) ProductionTowerCatalog.entry(type).orElseThrow().factory()
                        .create(type, owner, TeamId.RED, 1, grid, grid);
                lane.addTower(t);
                if (mode == Mode.TREE && i == 0) {
                    lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "p").stream()
                            .map(tag -> new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "job_plant_towers_" + tag,
                                    PlayerAugmentState.Outcome.SELECTED, null,
                                    tag.equals("p") ? new AugmentChoice(t.logicalId(), null, "") : AugmentChoice.none())).toList()));
                }
                if (t instanceof PlantCombatTower plant) plant.addGrowthRounds(7, lane);
                var a = t.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                actors.add(a);
                goals.add(new TowerAttackMonsterGoal(a));
            }
            lane.markWaveStarted(11);
            for (int i = 0; i < n; i++) {
                var a = actors.get(i);
                var t = a.runtimeTower();
                if ((mode == Mode.MEADOW || mode == Mode.GARDENER) && i == n - 1) {
                    t.syncHealth(20);
                    t.onStateChanged(lane);
                }
                if (match != null) {
                    match.plantTower(new CombatMatch.Unit(a.getUUID(), false, 1, t.primaryDamageType().ordinal(),
                            t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                            t.type().damage(), t.type().range(), a.chaseSpeedModifier(), 0, 0, t.aggroPriority()), t, 7234 + i);
                }
            }
            boolean reflect = soil == PlantSoil.DESERT && mode == Mode.FLOWER;
            for (int j = 0; j < count; j++) {
                var at = actors.getFirst().position().add(1.0 + .35 * j, 0, j * .1);
                double hp = j == 1 ? 60000 : 50000;
                var m = new Monster("plant_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, 20, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(37, j + 21));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Spawn failed");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.7 - j * .12);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            hp, 20, 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (reflect && j == 0) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var a : actors) a.runtimeTower().tick(lane);
                PlantSoilEnvironment.tick(lane, 20);
                if (match != null) match.plantClock(0, 20);
                for (int i = 0; i < n; i++) {
                    var a = actors.get(i);
                    var t = a.runtimeTower();
                    if (a.attackRange() <= 0) continue;
                    long seed = 3251L * tick + i;
                    a.getRandom().setSeed(seed);
                    if (match != null && soilOf(t.type()) == PlantSoil.PODZOL) {
                        var rng = new java.util.Random(seed);
                        double special = TowerBalanceRuntime.ability(t.type().id(), "superCritChance", 0) > 0
                                ? rng.nextDouble() : 0;
                        match.plantRoll(i, special, rng.nextDouble());
                    }
                    goals.get(i).tick();
                }
                if (reflect && tick == 1) {
                    actors.getFirst().hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(enemies.getFirst()), 20);
                }
                var members = new ArrayList<Member>();
                for (var a : actors) {
                    var t = a.runtimeTower();
                    members.add(new Member(t.health(), t.currentMaxHealth(), t.cooldownTicksRemaining(),
                            a.attackDamageAmount(null), a.attackRange(), a.attackIntervalTicks(),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_MAX_HEALTH_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_HEALTH_REGEN_PER_SECOND),
                            a.getX(), a.getZ(), t instanceof PandaTower panda && panda.dashing()));
                }
                var expected = new Frame(members, enemies.stream().map(e -> new Enemy(e.runtimeMonster().health(),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_RANGE_REDUCTION),
                        e.isDominated())).toList());
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var actual = read(match, n, count);
                    if (!expected.equals(actual)) throw new AssertionError(board.getLast().id() + " " + mode
                            + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    if (mode == Mode.TREE && tick == 1 && !match.state(n).plant().rooted()) {
                        throw new AssertionError("No root on entry");
                    }
                }
                for (var a : actors) a.aiStep();
                for (var e : enemies) e.aiStep();
            }
            return trace;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            PlantSoilStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static Frame read(CombatMatch match, int n, int count) {
        var members = new ArrayList<Member>();
        var enemies = new ArrayList<Enemy>();
        int charmed = -1;
        for (int i = 0; i < n; i++) {
            var out = match.state(i);
            var s = out.plant();
            if (s.controlled() > 0) charmed = (int) s.controlled() - 1;
            members.add(new Member(out.health(), out.effectiveMaxHealth(), s.cooldown(), s.power(), s.reach(),
                    s.period(), s.hpShare(), s.damageShare(), s.regen(), out.x(), out.z(), s.dashing() != 0));
        }
        for (int i = n; i < n + count; i++) {
            var out = match.state(i);
            var s = out.plant();
            enemies.add(new Enemy(out.health(), out.slow(), s.speed(), s.weak(), s.reduction(), s.rangeLoss(), i == charmed));
        }
        return new Frame(members, enemies);
    }
}
