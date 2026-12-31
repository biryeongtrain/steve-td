package kim.biryeong.semiontd.gametest;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.RoundPhase;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.job.DemonLordTowerJob;
import kim.biryeong.semiontd.summon.SummonResultType;
import kim.biryeong.semiontd.tower.income.IncomeTower;
import kim.biryeong.semiontd.tower.income.IncomeTowerBalance;
import kim.biryeong.semiontd.tower.income.IncomeTowerService;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class IncomeTowerGameTest {
    /** 침공군 모델 10종이 BIL에서 실제로 불러와지는지(발광·여러 축 회전 전처리를 거친 JSON 포함) 확인합니다. */
    @GameTest
    public void everyInvasionUnitModelLoadsThroughBil(GameTestHelper context) {
        for (String unit : IncomeTowerBalance.UNIT_IDS) {
            if ("creaking".equals(unit)) {
                continue; // 바닐라 모델을 씁니다.
            }
            require(kim.biryeong.semiontd.entity.model.SemionBilModelCache.load("semion-td:invasion/" + unit).isPresent(),
                    "The " + unit + " model must load.");
            var model = kim.biryeong.semiontd.entity.model.SemionBilModelCache.load("semion-td:invasion/" + unit).orElseThrow();
            require(kim.biryeong.semiontd.entity.model.BilDeathVisual.spawn(context.getLevel(),
                            net.minecraft.world.phys.Vec3.atBottomCenterOf(context.absolutePos(new BlockPos(1, 1, 1))), 90.0F, model, 1.0F),
                    "A dead " + unit + " must leave its death animation behind.");
        }
        context.succeed();
    }

    @GameTest(maxTicks = 20)
    public void incomeTowerTakesASlotPaysIncomeAndAttacksEveryWaveWithoutBeingConsumed(GameTestHelper context) {
        UUID owner = stableUuid("income-tower-owner");
        UUID enemy = stableUuid("income-tower-enemy");
        SemionGame game = null;
        try {
            game = startedGame(context, owner, enemy);
            PlayerEconomy economy = game.players().get(owner).economy();
            economy.addEmerald(100_000);
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            long incomeBefore = economy.income();
            long emeraldBefore = economy.emerald();
            int slotsBefore = game.towerCapacityUsed(owner);
            long buildCost = game.summonShop().find("goblin_scout").orElseThrow().gasCost();
            long incomePerLevel = game.summonShop().find("goblin_scout").orElseThrow().incomeGain();

            PlayerLane enemyBuildLane = game.playerLane(enemy).orElseThrow();
            game.players().get(enemy).economy().addEmerald(100_000);
            require(IncomeTowerService.build(game, enemy, emptyPosition(enemyBuildLane, 0), "goblin_scout")
                            == IncomeTowerService.Result.NOT_DEMON_LORD,
                    "Other builders must not build income towers.");
            require(game.summonMonster(enemy, "goblin_scout").type() != SummonResultType.SUCCESS,
                    "Invasion units must not be sold as ordinary income summons.");

            BlockPos position = emptyPosition(lane, 0);
            require(IncomeTowerService.build(game, owner, position, "goblin_scout") == IncomeTowerService.Result.SUCCESS,
                    "Building a goblin income tower must succeed.");
            GridPosition grid = GridPosition.from(position);
            require(lane.towerAt(grid) instanceof IncomeTower, "The lane must hold the income tower.");
            IncomeTower tower = (IncomeTower) lane.towerAt(grid);
            var towerEntities = context.getLevel().getEntitiesOfClass(
                    kim.biryeong.semiontd.entity.tower.SemionTowerEntity.class,
                    new net.minecraft.world.phys.AABB(position).inflate(3.0), entity -> entity.runtimeTower() == tower);
            if (towerEntities.isEmpty()) {
                context.fail(net.minecraft.network.chat.Component.literal("No income tower body near " + position));
                return;
            }
            var towerEntity = towerEntities.getFirst();
            net.minecraft.world.phys.Vec3 facing = net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, towerEntity.getYRot());
            // 레인 경로를 따라 입구 쪽(몹이 오는 쪽)을 봐야 합니다. 기본값(남쪽)이면 레인과 어긋납니다.
            var layout = lane.laneLayout();
            double progress = layout.progressAt(towerEntity.position());
            net.minecraft.world.phys.Vec3 upLane = layout.positionAt(Math.max(0.0, progress - 0.05))
                    .subtract(layout.positionAt(Math.min(1.0, progress + 0.05)));
            double length = Math.sqrt(upLane.x * upLane.x + upLane.z * upLane.z);
            if (length < 1.0e-6 || (facing.x * upLane.x + facing.z * upLane.z) / length < 0.9) {
                context.fail(net.minecraft.network.chat.Component.literal("Income tower must face up the lane: yaw="
                        + towerEntity.getYRot() + " facing=" + facing + " upLane=" + upLane));
                return;
            }
            require(game.towerCapacityUsed(owner) == slotsBefore + 1, "An income tower must take a tower slot.");
            require(economy.emerald() == emeraldBefore - buildCost, "Building must be paid in emerald.");
            require(economy.income() == incomeBefore + incomePerLevel, "Building must raise the round income.");
            require(!tower.canBeSold() && tower.sellRefundAmount() == 0,
                    "The diamond sale path must be closed for income towers.");

            require(IncomeTowerService.upgrade(game, owner, grid) == IncomeTowerService.Result.SUCCESS,
                    "Levelling the income tower must succeed.");
            require(tower.level() == 2, "Level up must raise the level.");
            var preview = IncomeTowerService.previewScale(game, tower.level(), IncomeTowerService.guardsAllies(owner));
            require(Math.abs(preview.health() - 1.1475) < 1.0E-6
                            && Math.abs(preview.attackDamage() - 1.1475) < 1.0E-6,
                    "One upgrade must raise the enemy preview from 85% to 114.75%.");
            require(economy.income() == incomeBefore + incomePerLevel * 2, "Each level must add its income.");
            require(economy.emerald() == emeraldBefore - buildCost - IncomeTowerBalance.upgradeCost(buildCost, 1),
                    "Level up must be paid in emerald.");

            BlockPos soldPosition = emptyPosition(lane, 0);
            require(IncomeTowerService.build(game, owner, soldPosition, "goblin_scout") == IncomeTowerService.Result.SUCCESS,
                    "A second tower must be buildable.");
            long emeraldBeforeSale = economy.emerald();
            require(IncomeTowerService.sell(game, owner, GridPosition.from(soldPosition)) == IncomeTowerService.Result.SUCCESS,
                    "Selling an income tower must succeed.");
            require(economy.emerald() == emeraldBeforeSale + IncomeTowerBalance.sellRefund(buildCost),
                    "Selling must refund part of the emerald.");
            require(economy.income() == incomeBefore + incomePerLevel * 2, "Selling must take back that tower's income.");

            PlayerLane enemyLane = game.playerLane(enemy).orElseThrow();
            for (var team : game.teams().values()) {
                team.laneGroup().disableMonsters();
            }
            int queuedBefore = enemyLane.queuedSummonCount();
            double threatBefore = enemyLane.queuedSummonThreat();
            int guard = game.remainingPrepareSeconds() * 20 + 40;
            while (game.phase() == RoundPhase.PREPARE_AND_SUMMON && guard-- > 0) {
                game.tick(context.getLevel().getServer());
            }
            require(game.phase() == RoundPhase.LANE_WAVE, "The prepare phase must end.");
            require(enemyLane.queuedSummonCount() == queuedBefore + 1,
                    "The income tower must send one unit to the targeted lane when prepare ends.");
            var goblin = game.summonShop().find("goblin_scout").orElseThrow();
            double expectedThreat = goblin.maxHealth() * preview.health() + goblin.attackDamage() * preview.attackDamage();
            require(Math.abs(enemyLane.queuedSummonThreat() - threatBefore - expectedThreat) < 1.0E-6,
                    "The enemy queue must contain the unit shown in the preview.");
            require(lane.towerAt(grid) == tower, "The income tower must stay after sending its unit.");
            require(tower.entityId().isEmpty(), "The income tower body must be hidden while the round is fought.");
            lane.resetForRound();
            require(tower.entityId().isPresent(), "The income tower body must come back for the next preparation.");
            context.succeed();
        } finally {
            if (game != null) {
                game.close();
            }
        }
    }

    @GameTest(maxTicks = 20)
    public void everyInvasionUnitStartsAtTheLevelOneRatioOnEitherSide(GameTestHelper context) {
        UUID owner = stableUuid("income-dispatch-owner");
        UUID enemy = stableUuid("income-dispatch-enemy");
        SemionGame game = startedGame(context, owner, enemy);
        try {
            var sender = game.players().get(owner);
            var scale = new IncomeTowerBalance.RoundScale(2.2, 2.0);
            var position = GridPosition.from(emptyPosition(game.playerLane(owner).orElseThrow(), 0));
            for (String id : IncomeTowerBalance.UNIT_IDS) {
                var unit = game.summonShop().find(id).orElseThrow();
                var tower = new IncomeTower(IncomeTowerService.towerType(unit), owner, TeamId.RED, 1, position, id);
                var sent = IncomeTowerService.createDispatch(game, sender, tower, TeamId.BLUE, 1, scale).orElseThrow();
                var guard = IncomeTowerService.createDispatch(game, sender, tower, TeamId.RED, 1, scale).orElseThrow();
                require(Math.abs(sent.maxHealth() - unit.maxHealth() * 2.2 * 0.85) < 1.0E-6
                                && Math.abs(sent.health() - sent.maxHealth()) < 1.0E-6
                                && Math.abs(sent.attackDamage() - unit.attackDamage() * 2.0 * 0.85) < 1.0E-6,
                        id + " must start at 85% of its round-scaled stats on an enemy lane.");
                require(Math.abs(guard.maxHealth() - unit.maxHealth() * 2.2 * 0.85) < 1.0E-6
                                && Math.abs(guard.attackDamage() - unit.attackDamage() * 2.0 * 0.85) < 1.0E-6,
                        id + " must start at 85% of its round-scaled stats when it guards its own team.");
            }
            context.succeed();
        } finally {
            game.close();
        }
    }

    /** 침공군 호위 패시브: 웨이브가 시작되면 유닛이 적 레인으로 가지 않고 아군 라인에 호위로 섭니다. */
    @GameTest(maxTicks = 20)
    public void invasionGuardKeepsTheUnitOnAnAlliedLane(GameTestHelper context) {
        UUID owner = stableUuid("income-guard-owner");
        UUID enemy = stableUuid("income-guard-enemy");
        SemionGame game = null;
        try {
            game = startedGame(context, owner, enemy);
            PlayerEconomy economy = game.players().get(owner).economy();
            economy.addEmerald(100_000);
            economy.addDiamond(100_000);
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            BlockPos position = emptyPosition(lane, 0);
            require(IncomeTowerService.build(game, owner, position, "goblin_scout") == IncomeTowerService.Result.SUCCESS,
                    "Building a goblin income tower must succeed.");
            for (int level = 2; level <= IncomeTowerBalance.MAX_LEVEL; level++) {
                require(IncomeTowerService.upgrade(game, owner, GridPosition.from(position)) == IncomeTowerService.Result.SUCCESS,
                        "The income tower must reach level " + level);
            }
            var incomeTower = (IncomeTower) lane.towerAt(GridPosition.from(position));
            var sent = IncomeTowerService.createDispatch(game, game.players().get(owner), incomeTower,
                    TeamId.BLUE, 1, IncomeTowerBalance.RoundScale.NONE).orElseThrow();
            var unit = game.summonShop().find("goblin_scout").orElseThrow();
            require(Math.abs(sent.maxHealth() - unit.maxHealth() * 2.04) < 1.0E-6
                            && Math.abs(sent.attackDamage() - unit.attackDamage() * 2.04) < 1.0E-6,
                    "A level-five enemy dispatch must have 204% of the round-scaled stats.");
            var state = kim.biryeong.semiontd.tower.demonlord.DemonLordStates.getOrCreate(owner);
            require(kim.biryeong.semiontd.tower.demonlord.DemonLordSkillShop.buyPassive(state, economy,
                            kim.biryeong.semiontd.tower.demonlord.DemonLordPassiveSlot.EIGHT,
                            kim.biryeong.semiontd.tower.demonlord.DemonLordPassive.INVASION_GUARD)
                            == kim.biryeong.semiontd.tower.demonlord.DemonLordSkillShop.Result.SUCCESS,
                    "The invasion guard passive must be bought.");

            PlayerLane enemyLane = game.playerLane(enemy).orElseThrow();
            for (var team : game.teams().values()) {
                team.laneGroup().disableMonsters();
            }
            int queuedBefore = enemyLane.queuedSummonCount();
            int guard = game.remainingPrepareSeconds() * 20 + 40;
            while (game.phase() == RoundPhase.PREPARE_AND_SUMMON && guard-- > 0) {
                game.tick(context.getLevel().getServer());
            }
            require(game.phase() == RoundPhase.LANE_WAVE, "The prepare phase must end.");
            require(enemyLane.queuedSummonCount() == queuedBefore, "A guarding unit must not be sent to the enemy.");
            var guards = lane.teamLanes().stream().flatMap(ally -> ally.towers().stream())
                    .filter(tower -> tower instanceof kim.biryeong.semiontd.tower.demonlord.InvasionGuardTower).toList();
            require(guards.size() == 1, "One guard must stand on an allied lane, found " + guards.size());
            require(guards.getFirst().isTemporaryCopy() && !guards.getFirst().countsForLaneDefense(),
                    "The guard is temporary and does not hold the lane on its own.");
            var preview = IncomeTowerService.previewScale(game, incomeTower.level(), IncomeTowerService.guardsAllies(owner));
            require(Math.abs(preview.health() - 2.04) < 1.0E-6 && Math.abs(preview.attackDamage() - 2.04) < 1.0E-6,
                    "A level-five guard keeps full level growth.");
            require(Math.abs(guards.getFirst().type().maxHealth() - unit.maxHealth() * 2.04) < 1.0E-6
                            && Math.abs(guards.getFirst().type().damage() - unit.attackDamage() * 2.04) < 1.0E-6,
                    "The deployed guard must match the level-five preview.");
            context.succeed();
        } finally {
            if (game != null) {
                game.close();
            }
        }
    }

    private static SemionGame startedGame(GameTestHelper context, UUID owner, UUID enemy) {
        SemionGame game = new SemionGame(
                EconomyConfig.defaultConfig(),
                WaveConfig.defaultConfig(),
                SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO))
        );
        require(game.selectJob(owner, DemonLordTowerJob.ID), "Income towers belong to the demon lord.");
        require(game.start(
                context.getLevel().getServer(),
                new ParticipantSelectionPlan(
                        MatchMode.NORMAL,
                        List.of(
                                new AssignedParticipant(owner, "income-red", TeamId.RED, 1),
                                new AssignedParticipant(enemy, "income-blue", TeamId.BLUE, 1)
                        ),
                        Set.of(),
                        2
                )
        ), "Income tower test game must start.");
        return game;
    }

    private static BlockPos emptyPosition(PlayerLane lane, int skip) {
        var bounds = lane.laneLayout().laneArea();
        int found = 0;
        for (int x = bounds.min().getX(); x <= bounds.max().getX(); x++) {
            for (int z = bounds.min().getZ(); z <= bounds.max().getZ(); z++) {
                BlockPos candidate = new BlockPos(x, bounds.min().getY(), z);
                if (lane.canPlaceTowerAt(candidate) && !lane.hasTowerAt(GridPosition.from(candidate))) {
                    if (found++ == skip) {
                        return candidate;
                    }
                }
            }
        }
        throw new AssertionError("No empty income tower position was found.");
    }

    private static UUID stableUuid(String seed) {
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
