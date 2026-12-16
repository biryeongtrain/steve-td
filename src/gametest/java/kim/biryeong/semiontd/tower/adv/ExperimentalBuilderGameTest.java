package kim.biryeong.semiontd.tower.adv;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.game.TowerUpgradeResult;
import kim.biryeong.semiontd.gametest.SyntheticArenaFactory;
import kim.biryeong.semiontd.job.AnimalAdvTowerJob;
import kim.biryeong.semiontd.job.InsectAdvTowerJob;
import kim.biryeong.semiontd.job.QueenAdvTowerJob;
import kim.biryeong.semiontd.job.UndeadAdvTowerJob;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import kim.biryeong.semiontd.tower.queen.QueenStates;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;

public final class ExperimentalBuilderGameTest {
    @GameTest
    public void animalUpgradeAndDeathUpdateSurvivingEntityHealth(GameTestHelper context) {
        play(context, AnimalAdvTowerJob.ID, 4, (game, owner, lane) -> {
            var first = place(game, owner, lane, 0, AdvTowers.T1_PIG_TOWER);
            var second = place(game, owner, lane, 1, AdvTowers.T1_PIG_TOWER);
            var rear = place(game, owner, lane, 2, AdvTowers.T1_PIG_TOWER);
            game.players().get(owner).economy().addMineral(100);
            require(ProductionTowerService.upgradeTower(game, owner, rear.originalPosition(),
                    AdvTowers.T2_PIG_TOWER.type().id()) == TowerUpgradeResult.SUCCESS, "Pig upgrade failed");
            var survivor = (EntityBackedTower) lane.towerAt(rear.originalPosition());
            lane.markWaveStarted(1);
            lane.killTower(first);
            lane.killTower(second);
            var entity = survivor.runtimeEntity(lane).orElseThrow();
            require(entity.getMaxHealth() == 265 && entity.getHealth() == 265, "Last survivor did not gain 100 HP");
            lane.resetForRound();
            require(survivor.currentMaxHealth() == 165, "Pig carried last survivor stacks to the next round");

            game.players().get(owner).economy().addMineral(150);
            require(ProductionTowerService.upgradeTower(game, owner, rear.originalPosition(),
                    AdvTowers.T3_PIG_TOWER.type().id()) == TowerUpgradeResult.SUCCESS, "Tier 3 pig upgrade failed");
            var grown = (EntityBackedTower) lane.towerAt(rear.originalPosition());
            game.players().get(owner).economy().addMineral(40);
            var spare = place(game, owner, lane, 3, AdvTowers.T1_PIG_TOWER);
            lane.markWaveStarted(2);
            lane.killTower(first);
            lane.killTower(second);
            var powered = grown.runtimeEntity(lane).orElseThrow();
            require(powered.getMaxHealth() == 515 && powered.getHealth() == 515,
                    "A pig with a surviving ally should have only its two stack bonuses");
            grown.syncHealth(100);
            powered.syncTowerState(grown);
            lane.killTower(spare);
            require(powered.getMaxHealth() == 1030 && powered.getHealth() == 615
                    && grown.modifyAttackDamage(powered, null, grown.type().damage()) == 82,
                    "A capped survivor should double stats and recover precisely the 515 extra HP");
            grown.onNearbyTowerDeath(lane, spare);
            require(grown.health() == 615 && powered.getHealth() == 615, "Repeated death healed the pig twice");
            lane.resetForRound();
            require(grown.currentMaxHealth() == 375, "Tier 3 survivor kept its bonus after the battle");
        });
    }

    @GameTest
    public void undeadStackAppliesImmediatelyAndSurvivesDeathAndUpgrade(GameTestHelper context) {
        play(context, UndeadAdvTowerJob.ID, 3, (game, owner, lane) -> {
            var zombie = place(game, owner, lane, 0, AdvTowers.T1_ZOMBIE_TOWER);
            var skeleton = place(game, owner, lane, 1, AdvTowers.T1_SKELETON_TOWER);
            game.players().get(owner).economy().addMineral(400);
            require(ProductionTowerService.upgradeTower(game, owner, skeleton.originalPosition(),
                    AdvTowers.T2_MELEE_TOWER.type().id()) == TowerUpgradeResult.SUCCESS, "Wither upgrade failed");
            lane.markWaveStarted(1);
            lane.killTower(lane.towerAt(skeleton.originalPosition()));
            require(Math.abs(zombie.runtimeEntity(lane).orElseThrow().getMaxHealth() - 127.2) < .01, "Missing legacy HP");
            lane.killTower(zombie);
            lane.resetForRound();
            var restored = zombie.runtimeEntity(lane).orElseThrow();
            require(Math.abs(restored.getMaxHealth() - 127.2) < .01 && Math.abs(restored.getHealth() - 127.2) < .01,
                    "Death erased the latest health stack");
            require(ProductionTowerService.upgradeTower(game, owner, zombie.originalPosition(),
                    AdvTowers.T2_ZOMBIE_TOWER.type().id()) == TowerUpgradeResult.SUCCESS, "Husk upgrade failed");
            require(Math.abs(lane.towerAt(zombie.originalPosition()).currentMaxHealth() - 275.6) < .01, "Lost legacy on upgrade");
        });
    }

    @GameTest
    public void queenUnlocksOnlyHerOwnCardsAndUsesAdvSuitStats(GameTestHelper context) {
        play(context, QueenAdvTowerJob.ID, 1, (game, owner, lane) -> {
            place(game, owner, lane, 0, AdvTowers.QUEEN);
            var offers = ProductionTowerService.availableTowers(game, owner);
            require(offers.size() == 1 && AdvTowers.find(offers.getFirst().type()) == AdvTowers.RANDOM_CARD_SOLDIER,
                    "Card shop must exclude a second queen and locked jokers");
            var state = QueenStates.state(owner);
            var next = state.peekNextCard();
            var card = (QueenCardTower) place(game, owner, lane, 1, AdvTowers.RANDOM_CARD_SOLDIER);
            QueenStates.onSelected(lane, "job_queen_towers_g2", AugmentConfig.defaults());
            require(state.jokerTickets() == 0, "Normal tickets must not unlock ADV jokers.");
            var config = new AugmentConfig(true, true, null, java.util.Map.of(
                    "job_queen_adv_towers_g1", java.util.Map.of("tickets", 1d)), Set.of());
            QueenStates.onSelected(lane, "job_queen_adv_towers_g1", config);
            require(state.jokerTickets() == 1, "ADV ticket override ignored.");
            var upcoming = state.peekNextCard();
            require(ProductionTowerService.placeTower(game, owner, floor(lane, 1), AdvTowers.JOKER.type().id())
                    != TowerPlacementResult.SUCCESS && state.jokerTickets() == 1, "A failed placement spent a ticket.");
            var joker = (QueenCardTower) place(game, owner, lane, 2, AdvTowers.JOKER);
            require(joker.isJoker() && state.jokerTickets() == 0 && joker.sellRefundAmount() == 0, "Invalid ADV joker.");
            require(state.peekNextCard().equals(upcoming), "Joker placement changed the next card.");
            require(ProductionTowerService.placeTower(game, owner, floor(lane, 3), AdvTowers.JOKER.type().id())
                    == TowerPlacementResult.TOWER_NOT_ALLOWED, "An exhausted ticket allowed a second joker.");
            lane.markWaveStarted(1);
            require(card.card().orElseThrow().equals(next), "Preview and placed card differ");
            require(state.rules() == QueenBalance.Rules.ADV && state.pokerHealthBonus() == 0, "Invalid queen rules");
            require(card.runtimeEntity(lane).orElseThrow().getMaxHealth() == state.rules().cardMaxHealth(next.suit()),
                    "Card received wrong suit stats or incomplete row bonus");
        });
    }

    @GameTest
    public void insectRevivalAndFirstWaveUpgrade(GameTestHelper context) {
        play(context, InsectAdvTowerJob.ID, 4, (game, owner, lane) -> {
            game.players().get(owner).economy().addMineral(100);
            var anchor = place(game, owner, lane, 0, AdvTowers.SPAWNER);
            var unit = place(game, owner, lane, 1, AdvTowers.SILVERFISH);
            var bee = place(game, owner, lane, 2, AdvTowers.BEE);
            var cell = bee.originalPosition();
            String next = AdvTowers.ENHANCED_BEE.type().id();
            require(ProductionTowerService.upgradeTower(game, owner, cell, next)
                    == TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET, "Bee upgraded before its first wave");
            require(ProductionTowerService.availableUpgrades(game, owner, unit.originalPosition()).isEmpty(),
                    "Fresh ADV insects must first fight a wave");
            lane.markWaveStarted(1);
            var entity = unit.runtimeEntity(lane).orElseThrow();
            require(entity.getMaxHealth() == 80, "Unexpected fresh power on ADV");
            entity.setHealth(0);
            require(!unit.isDestroyed(lane), "Unit did not enter revival");
            for (int tick = 0; tick < 80; tick++) unit.tick(lane);
            var revived = unit.runtimeEntity(lane).orElseThrow();
            require(revived != entity && revived.getMaxHealth() == 110, "Molting did not apply on revival");
            revived.setHealth(0);
            require(!unit.isDestroyed(lane), "Unit could not revive twice");
            lane.killTower(anchor);
            require(unit.isDestroyed(lane), "Broken spawner did not cancel pending revival");

            lane.resetForRound();
            require(ProductionTowerService.availableUpgrades(game, owner, cell).stream()
                    .anyMatch(option -> option.id().equals(next)), "Bee upgrade still hidden after first wave");
            require(ProductionTowerService.upgradeTower(game, owner, cell, next) == TowerUpgradeResult.SUCCESS,
                    "Bee upgrade remained locked after first wave");
            require(lane.towerAt(cell).currentMaxHealth() == 80, "Upgraded bee must start at 80% health");
        });
    }

    private static void play(GameTestHelper context, Identifier job, int choices, Scenario scenario) {
        var previous = TowerBalanceRuntime.current();
        var game = new SemionGame(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(),
                SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO)));
        UUID owner = UUID.randomUUID();
        try {
            ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
            require(game.selectJob(owner, job), "Experimental selection rejected");
            require(game.start(context.getLevel().getServer(), new ParticipantSelectionPlan(MatchMode.NORMAL,
                    List.of(new AssignedParticipant(owner, "adv-player", TeamId.RED, 1)), Set.of(), 1)), "Match failed");
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            require("EXPERIMENTAL".equals(game.players().get(owner).builderOrigin()), "Incorrect match origin");
            var offers = ProductionTowerService.availableTowers(game, owner);
            require(offers.size() == choices, "Wrong number of starter choices");
            var normal = AdvTowers.roleOf(offers.getFirst().type());
            require(ProductionTowerService.placeTower(game, owner, floor(lane, 0), normal.id())
                    == TowerPlacementResult.TOWER_NOT_ALLOWED, "Normal tower accepted by ADV");
            scenario.run(game, owner, lane);
        } finally {
            game.close();
            ProductionTowerCatalogs.reloadBuiltIns(previous);
        }
        context.succeed();
    }

    private static BlockPos floor(PlayerLane lane, int index) {
        BlockPos floor = lane.laneLayout().laneArea().min().offset(index + 1, 0, 2);
        lane.arenaWorld().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        return floor;
    }

    private static EntityBackedTower place(SemionGame game, UUID owner, PlayerLane lane, int index, AdvTowers unit) {
        var result = ProductionTowerService.placeTower(game, owner, floor(lane, index), unit.type().id());
        require(result == TowerPlacementResult.SUCCESS, "Placement failed for " + unit + " with " + result);
        return (EntityBackedTower) lane.towers().getLast();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface Scenario {
        void run(SemionGame game, UUID owner, PlayerLane lane);
    }
}
