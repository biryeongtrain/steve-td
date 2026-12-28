package kim.biryeong.semiontd.tower.fantasy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.game.TowerUpgradeResult;
import kim.biryeong.semiontd.gametest.SyntheticArenaFactory;
import kim.biryeong.semiontd.job.FantasyTowerJob;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class FantasyGameTest {
    @GameTest(maxTicks = 120)
    public void placementUpgradeAndRoundSettlementUseTheRealGame(GameTestHelper context) {
        TowerBalanceConfig defaults = TowerBalanceConfig.defaultConfig();
        UUID owner = stableUuid("fantasy-real-owner");
        SemionGame game = null;
        try {
            TowerBalanceRuntime.apply(defaults);
            ProductionTowerCatalogs.reloadBuiltIns(defaults);
            game = new SemionGame(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(),
                    SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO)));
            require(game.selectJob(owner, FantasyTowerJob.ID), "Fantasy job selection must succeed.");
            require(game.start(context.getLevel().getServer(), new ParticipantSelectionPlan(MatchMode.NORMAL,
                    List.of(new AssignedParticipant(owner, "fantasy-tester", TeamId.RED, 1)), Set.of(), 1)),
                    "Fantasy game must start.");
            game.players().get(owner).economy().addMineral(10_000);
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            JobContext jobContext = new JobContext(game, game.players().get(owner));
            FantasyTowerJob job = new FantasyTowerJob();

            GridPosition spring = grow(game, owner, lane, FantasyTowers.SPRING_FAIRY);
            job.onRoundEnded(jobContext, 1);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DAWN, 0)),
                    "A lone spring fairy must open dawn, got " + FantasyStates.state(owner));

            grow(game, owner, lane, FantasyTowers.STAR_FAIRY);
            job.onRoundEnded(jobContext, 2);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.GOLDEN, 10)),
                    "Equal production must open golden and add both outputs, got " + FantasyStates.state(owner));

            require(ProductionTowerService.upgradeTower(game, owner, spring,
                    FantasyTowers.RADIANT_SPRING_FAIRY.id()) == TowerUpgradeResult.SUCCESS, "Radiant upgrade must succeed.");
            job.onRoundEnded(jobContext, 3);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DAWN, 5)),
                    "The difference must drain darkness outside dark periods, got " + FantasyStates.state(owner));

            game.close();
            game = null;
            require(FantasyStates.state(owner).equals(FantasyStates.State.INITIAL), "Match close must clear the period.");
            context.succeed();
        } finally {
            if (game != null) {
                game.close();
            }
            FantasyStates.clear(owner);
        }
    }

    @GameTest(maxTicks = 120)
    public void periodsChangeStatsForOneRoundOnly(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = stableUuid("fantasy-period-owner");
        UUID other = stableUuid("fantasy-period-other");
        PlayerLane lane = lane(context, owner);
        AreaEffectLaneIndex.register(lane);
        prepareFloor(context);
        try {
            FantasyTower colorless = add(context, lane, FantasyTowers.COLORLESS_FAIRY, owner, new BlockPos(1, 2, 1));
            FantasyTower first = add(context, lane, FantasyTowers.RADIANT_SPRING_FAIRY, owner, new BlockPos(3, 2, 1));
            FantasyTower second = add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(5, 2, 1));
            add(context, lane, FantasyTowers.SPRING_FAIRY, other, new BlockPos(1, 2, 5));
            FantasyTower star = add(context, lane, FantasyTowers.DUSK_STAR_FAIRY, owner, new BlockPos(3, 2, 5));

            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(50, colorless.currentMaxHealth(), "Dawn colorless health");
            requireClose(200, first.currentMaxHealth(), "Dawn must count both own spring towers and no other owner's");
            requireClose(120, second.currentMaxHealth(), "Dawn spring health");
            requireClose(130, star.currentMaxHealth(), "Dawn star health");
            requireClose(200, first.health(), "A full tower must stay full");
            requireClose(200, entity(context, first).getMaxHealth(), "Entity health must match the runtime");
            requireClose(88, first.modifyIncomingDamage(entity(context, first), null, 100), "Dawn damage reduction");
            requireClose(0, first.permanentFlatDamageBonus(), "Dawn must not grant dusk damage");

            first.resetForRound(lane);
            requireClose(170, first.currentMaxHealth(), "Round reset must remove the bonus");
            requireClose(170, first.health(), "Round reset must restore full base health");

            colorless.resetForRound(lane);
            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(30, colorless.currentMaxHealth(), "Dusk must not grant dawn health");
            requireClose(2, colorless.permanentFlatDamageBonus(), "Dusk colorless damage");
            requireClose(3, first.permanentFlatDamageBonus(), "Dusk radiant damage");
            requireClose(1.5, star.permanentFlatDamageBonus(), "Dusk star damage");
            requireClose(100, first.modifyIncomingDamage(entity(context, first), null, 100), "Dusk must not reduce damage");

            startWave(lane, owner, FantasyPeriod.GOLDEN);
            requireClose(220, first.currentMaxHealth(), "Golden must add 10% on top of dawn health");
            requireClose(3, first.permanentFlatDamageBonus(), "Golden must also enable dusk");

            startWave(lane, owner, FantasyPeriod.DARK);
            requireClose(144.5, first.currentMaxHealth(), "Dark must cut health by 15%");
            requireClose(90, first.modifyAttackDamage(entity(context, first), null, 100), "Dark must cut damage by 10%");
            requireClose(0, first.permanentFlatDamageBonus(), "Dark must disable both effects");
            context.succeed();
        } finally {
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FantasyStates.clear(owner);
        }
    }

    @GameTest(maxTicks = 120)
    public void duskStarSplashesOnlyDuringDusk(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = stableUuid("fantasy-splash-owner");
        PlayerLane lane = lane(context, owner);
        List<SemionMonsterEntity> spawned = new ArrayList<>();
        AreaEffectLaneIndex.register(lane);
        prepareFloor(context);
        try {
            FantasyTower star = add(context, lane, FantasyTowers.DUSK_STAR_FAIRY, owner, new BlockPos(3, 2, 3));
            SemionTowerEntity source = entity(context, star);
            Vec3 center = source.position().add(0, 0, 2);
            Monster primary = spawn(context, lane, center, "fantasy-primary", spawned);
            Monster near = spawn(context, lane, center.add(1, 0, 0), "fantasy-near", spawned);
            Monster far = spawn(context, lane, center.add(3.5, 0, 0), "fantasy-far", spawned);

            startWave(lane, owner, FantasyPeriod.DAWN);
            star.onAttackResolved(source, spawned.getFirst(), 100, 100, 100, false);
            requireClose(1000, near.health(), "Dawn must not splash");

            startWave(lane, owner, FantasyPeriod.DUSK);
            star.onAttackResolved(source, spawned.getFirst(), 100, 100, 100, false);
            requireClose(948, near.health(), "One dusk tower must splash 52%");
            requireClose(1000, primary.health(), "Splash must exclude the primary target");
            requireClose(1000, far.health(), "Splash must stop at two blocks");
            context.succeed();
        } finally {
            spawned.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FantasyStates.clear(owner);
        }
    }

    /** 무색 요정을 놓고 지정한 2단계로 키웁니다. */
    private static GridPosition grow(SemionGame game, UUID owner, PlayerLane lane, TowerType target) {
        BlockPos position = emptyPosition(lane);
        require(ProductionTowerService.placeTower(game, owner, position, FantasyTowers.COLORLESS_FAIRY.id())
                == TowerPlacementResult.SUCCESS, "Colorless placement must succeed.");
        GridPosition grid = GridPosition.from(position);
        require(ProductionTowerService.upgradeTower(game, owner, grid, target.id())
                == TowerUpgradeResult.SUCCESS, target.id() + " upgrade must succeed.");
        return grid;
    }

    private static BlockPos emptyPosition(PlayerLane lane) {
        BlockBounds bounds = lane.laneLayout().laneArea();
        for (int x = bounds.min().getX(); x <= bounds.max().getX(); x++) {
            for (int z = bounds.min().getZ(); z <= bounds.max().getZ(); z++) {
                BlockPos candidate = new BlockPos(x, bounds.min().getY(), z);
                if (lane.canPlaceTowerAt(candidate) && !lane.hasTowerAt(GridPosition.from(candidate))) {
                    return candidate;
                }
            }
        }
        throw new AssertionError("No empty fantasy tower position was found.");
    }

    private static void startWave(PlayerLane lane, UUID owner, FantasyPeriod period) {
        FantasyStates.set(owner, new FantasyStates.State(period, 0));
        lane.towers().forEach(tower -> tower.onWaveStarted(lane, 1));
    }

    private static FantasyTower add(GameTestHelper context, PlayerLane lane, TowerType type, UUID owner, BlockPos position) {
        FantasyTower tower = new FantasyTower(TowerBalanceRuntime.resolve(type), owner, TeamId.RED, 1,
                GridPosition.from(context.absolutePos(position)));
        lane.addTower(tower);
        return tower;
    }

    private static SemionTowerEntity entity(GameTestHelper context, FantasyTower tower) {
        return (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow());
    }

    private static Monster spawn(GameTestHelper context, PlayerLane lane, Vec3 position, String id,
            List<SemionMonsterEntity> spawned) {
        Monster runtime = new Monster(id, TeamId.RED, 1, Optional.empty(), Optional.empty(), 1000.0, 0.0, 1.0,
                AttackKind.MELEE, "minecraft:zombie", 0L);
        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(runtime, lane.laneLayout());
        entity.setNoAi(true);
        entity.setPos(position.x, position.y, position.z);
        require(context.getLevel().addFreshEntity(entity), "Target monster must spawn.");
        runtime.markMinecraftEntitySpawned(entity.getId(), position.x, position.y, position.z);
        lane.activeMonsters().add(runtime);
        spawned.add(entity);
        return runtime;
    }

    private static PlayerLane lane(GameTestHelper context, UUID owner) {
        LaneRegionLayout layout = new LaneRegionLayout(
                1, Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 2, 2))),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 3)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 6))),
                BlockBounds.of(context.absolutePos(new BlockPos(0, 1, 0)), context.absolutePos(new BlockPos(7, 6, 7))),
                List.of(GridPosition.from(context.absolutePos(new BlockPos(5, 2, 6)))));
        return new PlayerLane(TeamId.RED, 1, owner, context.getLevel(), layout);
    }

    private static void prepareFloor(GameTestHelper context) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                BlockPos floor = context.absolutePos(new BlockPos(x, 1, z));
                context.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
                context.getLevel().setBlock(floor.above(), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    private static UUID stableUuid(String seed) {
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void requireClose(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > 1.0E-4) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }
}
